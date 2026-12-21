/*
 * baka_audio_linux.cpp — выходной аудиомост Baka Backer для Linux (ALSA).
 *
 * Поток микшера приложения пишет interleaved-PCM, здесь его принимает устройство вывода.
 * Через ALSA доступны все три сервера: PipeWire и PulseAudio отдают свои приёмники через
 * ALSA-плагины (устройства «pipewire», «pulse», «default»), а устройства «hw:…» открывают
 * железо напрямую, без микшера и ресемплинга (bit-perfect, эксклюзивный доступ).
 *
 * Сборка (см. задачу buildNativeAudioBridge в shared/build.gradle.kts):
 *   clang++ -std=c++17 -shared -fPIC -O2 -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
 *       baka_audio_linux.cpp -lasound -o libbaka_audio.so
 */
#include <jni.h>
#include <alsa/asoundlib.h>

#include <cctype>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace {

constexpr int FORMAT_S16 = 0;
constexpr int FORMAT_S24 = 1;
constexpr int FORMAT_S32 = 2;
constexpr int FORMAT_F32 = 3;

constexpr int FLAG_S16 = 1;
constexpr int FLAG_S24 = 2;
constexpr int FLAG_S32 = 4;
constexpr int FLAG_F32 = 8;
constexpr int FLAG_DIRECT = 16;   // железо открывается напрямую (hw:…), без преобразований
constexpr int FLAG_DEFAULT = 32;  // системное устройство по умолчанию
constexpr int FLAG_BUSY = 64;     // устройство занято другим процессом, возможности неизвестны
constexpr int FLAG_UNPLUGGED = 128;  // выход без подключённого приёмника (HDMI/DP без монитора)

constexpr int KIND_INTERNAL = 0;
constexpr int KIND_USB = 1;
constexpr int KIND_WIRED = 2;
constexpr int KIND_HDMI = 3;
constexpr int KIND_BLUETOOTH = 4;

constexpr int BRIDGE_VERSION = 1;
constexpr char FIELD_SEPARATOR = '\x01';

std::mutex g_error_mutex;
std::string g_error;

void setError(const std::string& message) {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    g_error = message;
}

std::string takeError() {
    std::lock_guard<std::mutex> lock(g_error_mutex);
    std::string message = g_error;
    g_error.clear();
    return message;
}

std::string alsaError(const char* what, int code) {
    return std::string(what) + ": " + snd_strerror(code);
}

snd_pcm_format_t alsaFormat(int format) {
    switch (format) {
        case FORMAT_S16: return SND_PCM_FORMAT_S16_LE;
        case FORMAT_S24: return SND_PCM_FORMAT_S24_LE;
        case FORMAT_S32: return SND_PCM_FORMAT_S32_LE;
        default: return SND_PCM_FORMAT_FLOAT_LE;
    }
}

int formatBytes(int format) {
    return format == FORMAT_S16 ? 2 : 4;
}

std::string jstringToStd(JNIEnv* env, jstring value) {
    if (!value) return std::string();
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (!chars) return std::string();
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}

std::string toLower(std::string text) {
    for (char& c : text) c = (char) std::tolower((unsigned char) c);
    return text;
}

std::string trim(const std::string& text) {
    size_t start = text.find_first_not_of(" \t\r\n");
    if (start == std::string::npos) return std::string();
    size_t end = text.find_last_not_of(" \t\r\n");
    return text.substr(start, end - start + 1);
}

bool contains(const std::string& haystack, const char* needle) {
    return toLower(haystack).find(needle) != std::string::npos;
}

struct CardInfo {
    std::string id;      // «Generic_1» — часть имени PCM: hw:CARD=Generic_1,DEV=0
    std::string name;    // «HD-Audio Generic», «ME6S»
    std::string driver;  // «snd_hda_intel», «snd_usb_audio»
};

/** Карта по индексу: идентификатор, имя и драйвер через интерфейс управления. */
bool queryCard(int index, CardInfo* info) {
    const std::string ctlName = "hw:" + std::to_string(index);
    snd_ctl_t* ctl = nullptr;
    if (snd_ctl_open(&ctl, ctlName.c_str(), 0) < 0) return false;
    snd_ctl_card_info_t* cardInfo;
    snd_ctl_card_info_alloca(&cardInfo);
    const bool ok = snd_ctl_card_info(ctl, cardInfo) >= 0;
    if (ok) {
        const char* id = snd_ctl_card_info_get_id(cardInfo);
        const char* name = snd_ctl_card_info_get_name(cardInfo);
        const char* driver = snd_ctl_card_info_get_driver(cardInfo);
        if (id) info->id = id;
        if (name) info->name = name;
        if (driver) info->driver = driver;
    }
    snd_ctl_close(ctl);
    return ok;
}

/** HDMI-, DisplayPort- или SPDIF-выход: имя PCM начинается с «hdmi:» либо в идентификаторе есть hdmi/dp. */
bool isDigitalDisplay(const std::string& pcmName, const std::string& deviceId, const std::string& deviceName) {
    if (pcmName.rfind("hdmi", 0) == 0) return true;
    const std::string text = toLower(deviceId + " " + deviceName);
    if (text.find("hdmi") != std::string::npos || text.find("displayport") != std::string::npos) return true;
    return text.rfind("dp", 0) == 0 || text.find(" dp ") != std::string::npos;
}

/** Тип физического выхода — им классифицируется устройство в списке Hi-Fi. */
int classifyKind(const std::string& pcmName, const std::string& deviceId, const std::string& deviceName,
                 const CardInfo& card) {
    if (contains(card.driver, "usb")) return KIND_USB;
    if (isDigitalDisplay(pcmName, deviceId, deviceName)) return KIND_HDMI;
    if (contains(card.driver, "bluez") || contains(card.driver, "btusb")) return KIND_BLUETOOTH;
    if (contains(deviceName, "headphone") || contains(deviceName, "line out") || contains(deviceName, "line-out")) {
        return KIND_WIRED;
    }
    return KIND_INTERNAL;
}

/** Стандартные частоты, которые проверяются у устройства (для bit-perfect нужен точный список). */
const unsigned int STANDARD_RATES[] = {8000, 11025, 16000, 22050, 32000, 44100, 48000, 64000,
                                       88200, 96000, 176400, 192000, 352800, 384000};

/**
 * Возможности устройства: форматы, диапазон частот и каналов. Устройства-плагины
 * (default / pipewire / pulse) принимают любой формат и сами приводят его к серверу.
 * Возвращает false, если открыть устройство для опроса не удалось (занято, сервер не запущен);
 * [openError] получает код ошибки ALSA. В [rates] перечисляются через запятую стандартные
 * частоты, которые железо принимает точно, без пересэмплирования.
 */
bool probeCapabilities(const std::string& pcmName, int* flags, unsigned int* minRate, unsigned int* maxRate,
                       unsigned int* minChannels, unsigned int* maxChannels, std::string* rates, int* openError) {
    *openError = 0;
    *minRate = 8000;
    *maxRate = 384000;
    *minChannels = 1;
    *maxChannels = 2;
    rates->clear();
    snd_pcm_t* pcm = nullptr;
    const int err = snd_pcm_open(&pcm, pcmName.c_str(), SND_PCM_STREAM_PLAYBACK, SND_PCM_NONBLOCK);
    if (err < 0 || !pcm) {
        *openError = err;
        *flags |= FLAG_S16 | FLAG_S32 | FLAG_F32;
        return false;
    }
    snd_pcm_hw_params_t* params;
    snd_pcm_hw_params_alloca(&params);
    if (snd_pcm_hw_params_any(pcm, params) >= 0) {
        if (snd_pcm_hw_params_test_format(pcm, params, SND_PCM_FORMAT_S16_LE) == 0) *flags |= FLAG_S16;
        if (snd_pcm_hw_params_test_format(pcm, params, SND_PCM_FORMAT_S24_LE) == 0) *flags |= FLAG_S24;
        if (snd_pcm_hw_params_test_format(pcm, params, SND_PCM_FORMAT_S32_LE) == 0) *flags |= FLAG_S32;
        if (snd_pcm_hw_params_test_format(pcm, params, SND_PCM_FORMAT_FLOAT_LE) == 0) *flags |= FLAG_F32;
        int dir = 0;
        unsigned int value = 0;
        snd_pcm_hw_params_get_rate_min(params, &value, &dir);
        if (value > 0) *minRate = value;
        snd_pcm_hw_params_get_rate_max(params, &value, &dir);
        if (value > 0) *maxRate = value;
        snd_pcm_hw_params_get_channels_min(params, &value);
        if (value > 0) *minChannels = value;
        snd_pcm_hw_params_get_channels_max(params, &value);
        if (value > 0) *maxChannels = value;
        if ((*flags & (FLAG_S16 | FLAG_S24 | FLAG_S32 | FLAG_F32)) == 0) *flags |= FLAG_S16 | FLAG_S32 | FLAG_F32;
        for (unsigned int rate : STANDARD_RATES) {
            if (snd_pcm_hw_params_test_rate(pcm, params, rate, 0) != 0) continue;
            if (!rates->empty()) *rates += ',';
            *rates += std::to_string(rate);
        }
    } else {
        *flags |= FLAG_S16 | FLAG_S32 | FLAG_F32;
    }
    snd_pcm_close(pcm);
    return true;
}

/** «HD-Audio Generic\nALC897 Analog» → «HD-Audio Generic • ALC897 Analog». */
std::string joinDescription(const std::string& description) {
    std::string joined;
    size_t start = 0;
    while (start <= description.size()) {
        size_t end = description.find('\n', start);
        const std::string line = trim(description.substr(start, end == std::string::npos ? std::string::npos : end - start));
        if (!line.empty() && line.rfind("I/O:", 0) != 0) {
            if (!joined.empty()) joined += " • ";
            joined += line;
        }
        if (end == std::string::npos) break;
        start = end + 1;
    }
    return joined;
}

/** Поля записи разделены U+0001: id, name, kind, flags, minRate, maxRate, minChannels, maxChannels, rates. */
std::string encodeDevice(const std::string& id, const std::string& name, int kind, int flags, unsigned int minRate,
                         unsigned int maxRate, unsigned int minChannels, unsigned int maxChannels,
                         const std::string& rates) {
    std::string entry = id;
    for (const std::string& field : {name, std::to_string(kind), std::to_string(flags), std::to_string(minRate),
                                     std::to_string(maxRate), std::to_string(minChannels),
                                     std::to_string(maxChannels), rates}) {
        entry += FIELD_SEPARATOR;
        entry += field;
    }
    return entry;
}

/**
 * Устройства серверов звука — ALSA-плагины PipeWire и PulseAudio и системный «default».
 * Имена берутся из подсказок конфигурации ALSA; новых alsa-lib в подсказках нет железных
 * устройств «hw:», поэтому они перечисляются отдельно, через интерфейс управления.
 */
void appendServerDevices(std::vector<std::string>* entries) {
    void** hints = nullptr;
    if (snd_device_name_hint(-1, "pcm", &hints) < 0 || !hints) return;
    for (void** cursor = hints; cursor && *cursor; cursor++) {
        void* hint = *cursor;
        char* rawName = snd_device_name_get_hint(hint, "NAME");
        if (!rawName) continue;
        const std::string name(rawName);
        free(rawName);
        const bool isDefault = name == "default";
        const bool isPipewire = name == "pipewire";
        const bool isPulse = name == "pulse";
        if (!isDefault && !isPipewire && !isPulse) continue;
        char* rawDesc = snd_device_name_get_hint(hint, "DESC");
        const std::string description = rawDesc ? std::string(rawDesc) : std::string();
        if (rawDesc) free(rawDesc);
        const std::string label = joinDescription(description);

        int flags = 0;
        std::string title;
        if (isDefault) {
            flags = FLAG_DEFAULT;
            title = "По умолчанию" + (label.empty() ? std::string() : " • " + label);
        } else {
            title = isPipewire ? "PipeWire" : "PulseAudio";
            if (!label.empty()) title += " • " + label;
        }
        unsigned int minRate, maxRate, minChannels, maxChannels;
        std::string rates;
        int openError = 0;
        if (!probeCapabilities(name, &flags, &minRate, &maxRate, &minChannels, &maxChannels, &rates, &openError)) {
            flags |= FLAG_BUSY;
        }
        entries->push_back(encodeDevice(name, title, KIND_INTERNAL, flags, minRate, maxRate, minChannels, maxChannels, rates));
    }
    snd_device_name_free_hint(hints);
}

/** Железные устройства вывода: карта за картой, каждое PCM-устройство с воспроизведением. */
void appendHardwareDevices(std::vector<std::string>* entries) {
    int card = -1;
    while (snd_card_next(&card) >= 0 && card >= 0) {
        CardInfo info;
        if (!queryCard(card, &info)) continue;
        const std::string ctlName = "hw:" + std::to_string(card);
        snd_ctl_t* ctl = nullptr;
        if (snd_ctl_open(&ctl, ctlName.c_str(), 0) < 0) continue;
        int device = -1;
        while (snd_ctl_pcm_next_device(ctl, &device) >= 0 && device >= 0) {
            snd_pcm_info_t* pcmInfo;
            snd_pcm_info_alloca(&pcmInfo);
            snd_pcm_info_set_device(pcmInfo, (unsigned int) device);
            snd_pcm_info_set_subdevice(pcmInfo, 0);
            snd_pcm_info_set_stream(pcmInfo, SND_PCM_STREAM_PLAYBACK);
            // ошибка: у этого устройства нет направления воспроизведения
            if (snd_ctl_pcm_info(ctl, pcmInfo) < 0) continue;
            const char* rawDeviceName = snd_pcm_info_get_name(pcmInfo);
            const char* rawDeviceId = snd_pcm_info_get_id(pcmInfo);
            const std::string deviceName = rawDeviceName && *rawDeviceName ? rawDeviceName : "PCM " + std::to_string(device);
            const std::string deviceId = rawDeviceId ? rawDeviceId : "";
            // HDMI- и DisplayPort-выходы открываются плагином «hdmi:» — он выставляет статусные биты IEC958
            const std::string id = (isDigitalDisplay("", deviceId, deviceName) ? "hdmi:CARD=" : "hw:CARD=") + info.id +
                ",DEV=" + std::to_string(device);
            const int kind = classifyKind(id, deviceId, deviceName, info);
            const std::string title = info.name.empty() ? deviceName : info.name + " • " + deviceName;

            int flags = FLAG_DIRECT;
            unsigned int minRate, maxRate, minChannels, maxChannels;
            std::string rates;
            int openError = 0;
            if (!probeCapabilities(id, &flags, &minRate, &maxRate, &minChannels, &maxChannels, &rates, &openError)) {
                // занят другим процессом либо приёмник не подключён (у HDMI/DP нет монитора)
                flags |= openError == -EBUSY ? FLAG_BUSY : FLAG_UNPLUGGED;
            }
            entries->push_back(encodeDevice(id, title, kind, flags, minRate, maxRate, minChannels, maxChannels, rates));
        }
        snd_ctl_close(ctl);
    }
}

/** Открытый поток вывода; указатель на него передаётся в Java как long. */
struct Stream {
    snd_pcm_t* pcm = nullptr;
    unsigned int rate = 0;
    unsigned int channels = 0;
    int format = FORMAT_F32;
    int frameBytes = 0;
    snd_pcm_uframes_t periodFrames = 0;
    snd_pcm_uframes_t bufferFrames = 0;
    bool direct = false;
    // запись, пауза и сброс приходят из разных потоков Java
    std::mutex mutex;
};

jlong failOpen(Stream* stream, std::string* error, const char* what, int code) {
    *error = alsaError(what, code);
    if (stream->pcm) snd_pcm_close(stream->pcm);
    delete stream;
    return 0;
}

/**
 * Настраивает и открывает поток. В direct-режиме частота, формат и число каналов должны
 * совпасть с возможностями железа точно — иначе bit-perfect невозможен и открыт не будет.
 */
jlong openStream(const std::string& name, unsigned int rate, unsigned int channels, int format, bool direct,
                 snd_pcm_uframes_t requestedPeriod, snd_pcm_uframes_t requestedBuffer, std::string* error) {
    Stream* stream = new Stream();
    stream->rate = rate;
    stream->channels = channels;
    stream->format = format;
    stream->frameBytes = formatBytes(format) * (int) channels;
    stream->direct = direct;

    const int mode = direct ? SND_PCM_NO_AUTO_RESAMPLE | SND_PCM_NO_AUTO_CHANNELS | SND_PCM_NO_AUTO_FORMAT : 0;
    int err = snd_pcm_open(&stream->pcm, name.c_str(), SND_PCM_STREAM_PLAYBACK, mode);
    if (err < 0) {
        stream->pcm = nullptr;
        return failOpen(stream, error, "Не удалось открыть устройство вывода", err);
    }

    snd_pcm_hw_params_t* params;
    snd_pcm_hw_params_alloca(&params);
    snd_pcm_sw_params_t* swParams;
    snd_pcm_sw_params_alloca(&swParams);

    err = snd_pcm_hw_params_any(stream->pcm, params);
    if (err >= 0) err = snd_pcm_hw_params_set_access(stream->pcm, params, SND_PCM_ACCESS_RW_INTERLEAVED);
    if (err >= 0) err = snd_pcm_hw_params_set_format(stream->pcm, params, alsaFormat(format));
    if (err >= 0 && direct) err = snd_pcm_hw_params_set_rate_resample(stream->pcm, params, 0);
    // direct: только точное совпадение (dir = 0); плагин может округлить до поддерживаемой
    if (err >= 0) err = snd_pcm_hw_params_set_rate(stream->pcm, params, stream->rate, direct ? 0 : 1);
    if (err >= 0) err = snd_pcm_hw_params_set_channels(stream->pcm, params, stream->channels);
    if (err < 0) return failOpen(stream, error, "Устройство не поддерживает запрошенный формат", err);

    snd_pcm_uframes_t period = requestedPeriod > 0 ? requestedPeriod : 480;
    snd_pcm_uframes_t buffer = requestedBuffer > 0 ? requestedBuffer : period * 4;
    int dir = 0;
    if (period < 16) period = 16;
    if (buffer < period * 2) buffer = period * 2;
    err = snd_pcm_hw_params_set_period_size_near(stream->pcm, params, &period, &dir);
    if (err >= 0) err = snd_pcm_hw_params_set_buffer_size_near(stream->pcm, params, &buffer);
    if (err >= 0) err = snd_pcm_hw_params(stream->pcm, params);
    if (err < 0) return failOpen(stream, error, "Не удалось настроить буфер устройства", err);
    snd_pcm_hw_params_get_period_size(params, &stream->periodFrames, &dir);
    snd_pcm_hw_params_get_buffer_size(params, &stream->bufferFrames);

    // Воспроизведение начинается, когда буфер заполнен целиком: запас на джиттер планировщика
    err = snd_pcm_sw_params_current(stream->pcm, swParams);
    if (err >= 0) err = snd_pcm_sw_params_set_avail_min(stream->pcm, swParams, stream->periodFrames);
    if (err >= 0) err = snd_pcm_sw_params_set_start_threshold(stream->pcm, swParams, stream->bufferFrames);
    if (err >= 0) err = snd_pcm_sw_params(stream->pcm, swParams);
    if (err < 0) return failOpen(stream, error, "Не удалось настроить программные параметры", err);
    return (jlong) (intptr_t) stream;
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nVersion(JNIEnv*, jobject) {
    return BRIDGE_VERSION;
}

JNIEXPORT jstring JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nLastError(JNIEnv* env, jobject) {
    std::string message = takeError();
    return message.empty() ? nullptr : env->NewStringUTF(message.c_str());
}

/**
 * Перечисляет устройства вывода — сначала серверы (default / pipewire / pulse), затем железо.
 * Поля записи разделены U+0001: id, name, kind, flags, minRate, maxRate, minChannels, maxChannels.
 */
JNIEXPORT jobjectArray JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nListDevices(JNIEnv* env, jobject) {
    std::vector<std::string> entries;
    appendServerDevices(&entries);
    appendHardwareDevices(&entries);

    jclass stringClass = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray((jsize) entries.size(), stringClass, nullptr);
    for (jsize i = 0; i < (jsize) entries.size(); i++) {
        jstring value = env->NewStringUTF(entries[i].c_str());
        env->SetObjectArrayElement(result, i, value);
        env->DeleteLocalRef(value);
    }
    return result;
}

/** Открывает поток вывода; 0 — ошибка (текст доступен через nLastError). */
JNIEXPORT jlong JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nOpen(JNIEnv* env, jobject, jstring deviceId, jint sampleRate,
                                                    jint channels, jint format, jboolean direct, jint periodFrames,
                                                    jint bufferFrames) {
    // пустое имя — устройство по умолчанию (обычный PCM «default»)
    std::string name = jstringToStd(env, deviceId);
    if (name.empty()) name = "default";
    std::string error;
    const jlong handle = openStream(
        name,
        sampleRate > 0 ? (unsigned int) sampleRate : 48000u,
        channels > 0 ? (unsigned int) channels : 2u,
        format,
        direct == JNI_TRUE,
        (snd_pcm_uframes_t) (periodFrames > 0 ? periodFrames : 0),
        (snd_pcm_uframes_t) (bufferFrames > 0 ? bufferFrames : 0),
        &error);
    if (!handle) setError(error);
    return handle;
}

/**
 * Блокирующая запись: возвращает число принятых кадров (может быть меньше запрошенного —
 * устройство принимает данные периодами) либо -1 (причина — в nLastError).
 */
JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nWrite(JNIEnv* env, jobject, jlong handle, jbyteArray data,
                                                     jint offset, jint length) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return -1;
    std::lock_guard<std::mutex> lock(stream->mutex);
    const int frameBytes = stream->frameBytes;
    if (frameBytes <= 0 || length <= 0 || length % frameBytes != 0) return -1;
    const snd_pcm_uframes_t frames = (snd_pcm_uframes_t) (length / frameBytes);

    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return -1;
    const char* src = (const char*) bytes + offset;
    snd_pcm_uframes_t done = 0;
    int failure = 0;
    while (done < frames) {
        const snd_pcm_sframes_t written = snd_pcm_writei(stream->pcm, src + done * frameBytes, frames - done);
        if (written >= 0) {
            done += (snd_pcm_uframes_t) written;
            break;
        }
        if (written == -EPIPE || written == -ESTRPIPE) {
            // недогруз буфера (underrun) либо приостановка устройства: перезапускаем поток
            int recovered = written == -ESTRPIPE ? snd_pcm_resume(stream->pcm) : 0;
            while (recovered == -EAGAIN) {
                struct timespec pause = {0, 20000000L};  // 20 мс
                nanosleep(&pause, nullptr);
                recovered = snd_pcm_resume(stream->pcm);
            }
            if (recovered < 0) recovered = snd_pcm_prepare(stream->pcm);
            if (recovered < 0) {
                failure = recovered;
                break;
            }
            continue;
        }
        failure = (int) written;
        break;
    }
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    if (failure != 0) {
        setError(alsaError("Ошибка записи в устройство вывода", failure));
        return -1;
    }
    return (jint) done;
}

/** Кадры, которые устройство примет прямо сейчас. */
JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nWritableFrames(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return 0;
    std::lock_guard<std::mutex> lock(stream->mutex);
    const snd_pcm_sframes_t avail = snd_pcm_avail_update(stream->pcm);
    return avail > 0 ? (jint) avail : 0;
}

/** Кадры, записанные в устройство, но ещё не прозвучавшие (задержка вывода). */
JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nDelayFrames(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return 0;
    std::lock_guard<std::mutex> lock(stream->mutex);
    snd_pcm_sframes_t delay = 0;
    if (snd_pcm_delay(stream->pcm, &delay) < 0 || delay < 0) return 0;
    return (jint) delay;
}

JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nPeriodFrames(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    return stream ? (jint) stream->periodFrames : 0;
}

JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nBufferFrames(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    return stream ? (jint) stream->bufferFrames : 0;
}

/** Пауза: drain = доиграть записанное, иначе сбросить непрозвучавшее. */
JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nPause(JNIEnv*, jobject, jlong handle, jboolean drain) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    std::lock_guard<std::mutex> lock(stream->mutex);
    if (drain == JNI_TRUE) {
        snd_pcm_drain(stream->pcm);
    } else {
        snd_pcm_drop(stream->pcm);
    }
    // после drain/drop поток в состоянии SETUP и не принимает запись — возвращаем в PREPARED
    snd_pcm_prepare(stream->pcm);
}

/** Сбрасывает непрозвучавшее; воспроизведение возобновится, когда буфер снова заполнится. */
JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nFlush(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    std::lock_guard<std::mutex> lock(stream->mutex);
    snd_pcm_drop(stream->pcm);
    snd_pcm_prepare(stream->pcm);
}

JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nClose(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    {
        std::lock_guard<std::mutex> lock(stream->mutex);
        snd_pcm_close(stream->pcm);
        stream->pcm = nullptr;
    }
    delete stream;
}

}  // extern "C"
