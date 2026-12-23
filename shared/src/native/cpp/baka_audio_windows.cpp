/*
 * baka_audio_windows.cpp — выходной аудиомост Baka Backer для Windows (WASAPI).
 *
 * Общий режим (shared): поток идёт через системный микшер; Windows приводит его к формату
 * микшера (AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM). Прямой режим (exclusive): устройство
 * открывается исключительно для приложения с точным форматом потока — без микшера и
 * ресемплинга (bit-perfect, «WASAPI Exclusive»).
 *
 * Сборка (MSVC, задача buildNativeAudioBridge в shared/build.gradle.kts):
 *   cl /LD /O2 /EHsc /utf-8 /MT /I"%JAVA_HOME%\include" /I"%JAVA_HOME%\include\win32" baka_audio_windows.cpp
 *      /link ole32.lib user32.lib advapi32.lib
 * Минимум Windows 10 (AUTOCONVERTPCM / SRC_DEFAULT_QUALITY). Идентификаторы интерфейсов
 * и ключей свойств определены здесь вручную под собственными именами (стандартные уже заняты
 * заголовками SDK), поэтому сборка не зависит ни от initguid.h, ни от uuid.lib
 * (одинаково для MSVC и mingw-w64).
 */
#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#include <mmdeviceapi.h>
#include <audioclient.h>
#include <mmreg.h>
#include <propidl.h>

#include <jni.h>

#include <cstdint>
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
constexpr int FLAG_DIRECT = 16;   // есть эксклюзивный режим (WASAPI Exclusive)
constexpr int FLAG_DEFAULT = 32;  // системное устройство по умолчанию

constexpr int KIND_INTERNAL = 0;
constexpr int KIND_USB = 1;
constexpr int KIND_WIRED = 2;
constexpr int KIND_HDMI = 3;
constexpr int KIND_BLUETOOTH = 4;

constexpr int BRIDGE_VERSION = 1;
constexpr char FIELD_SEPARATOR = '\x01';
constexpr DWORD WRITE_WAIT_TIMEOUT_MS = 2000;

// KSDATAFORMAT_SUBTYPE_PCM и KSDATAFORMAT_SUBTYPE_IEEE_FLOAT
constexpr GUID SUBTYPE_PCM = {0x00000001, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71}};
constexpr GUID SUBTYPE_IEEE_FLOAT = {0x00000003, 0x0000, 0x0010, {0x80, 0x00, 0x00, 0xaa, 0x00, 0x38, 0x9b, 0x71}};

// Идентификаторы COM-интерфейсов WASAPI. Под стандартными именами (CLSID_MMDeviceEnumerator
// и т. п.) их уже объявляют заголовки SDK — свои определения конфликтовали бы с ними.
constexpr CLSID CLSID_BAKA_MMDEVICE_ENUMERATOR = {
    0xbcde0395, 0xe52f, 0x467c, {0x8e, 0x3d, 0xc4, 0x57, 0x92, 0x91, 0x69, 0x2e}};
constexpr IID IID_BAKA_IMMDEVICE_ENUMERATOR = {
    0xa95664d2, 0x9614, 0x4f35, {0xa7, 0x46, 0xde, 0x8d, 0xb6, 0x36, 0x17, 0xe6}};
constexpr IID IID_BAKA_AUDIOCLIENT = {
    0x1cb9ad4c, 0xdbfa, 0x4c32, {0xb1, 0x78, 0xc2, 0xf5, 0x68, 0xa7, 0x03, 0xb2}};
constexpr IID IID_BAKA_AUDIORENDERCLIENT = {
    0xf294acfc, 0x3146, 0x4483, {0xa7, 0xbf, 0xad, 0xdc, 0xa7, 0xc2, 0x60, 0xe2}};

// AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED: в старых заголовках mingw-w64 может отсутствовать
#ifndef AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED
#define AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED ((HRESULT)0x88900019L)
#endif
constexpr HRESULT HR_BUFFER_SIZE_NOT_ALIGNED = AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED;

// Ключи свойств устройства (functiondiscoverykeys_devpkey.h)
constexpr PROPERTYKEY PKEY_DEVICE_FRIENDLY_NAME = {
    0xa45c254e, 0xdf1c, 0x4efd, {0x80, 0x20, 0x67, 0xd1, 0x46, 0xa8, 0x50, 0xe0}, 14};
constexpr PROPERTYKEY PKEY_DEVICE_ENUMERATOR_NAME = {
    0xa45c254e, 0xdf1c, 0x4efd, {0x80, 0x20, 0x67, 0xd1, 0x46, 0xa8, 0x50, 0xe0}, 24};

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

std::string utf8Of(const wchar_t* text, int length) {
    if (!text || length <= 0) return std::string();
    const int size = WideCharToMultiByte(CP_UTF8, 0, text, length, nullptr, 0, nullptr, nullptr);
    if (size <= 0) return std::string();
    std::string result((size_t) size, '\0');
    WideCharToMultiByte(CP_UTF8, 0, text, length, &result[0], size, nullptr, nullptr);
    return result;
}

std::string lastErrorText(const char* what, HRESULT hr) {
    LPWSTR buffer = nullptr;
    const DWORD length = FormatMessageW(
        FORMAT_MESSAGE_ALLOCATE_BUFFER | FORMAT_MESSAGE_FROM_SYSTEM | FORMAT_MESSAGE_IGNORE_INSERTS,
        nullptr, (DWORD) hr, MAKELANGID(LANG_NEUTRAL, SUBLANG_DEFAULT), reinterpret_cast<LPWSTR>(&buffer), 0, nullptr);
    char code[16];
    snprintf(code, sizeof(code), "0x%08lX", (unsigned long) hr);
    std::string result = std::string(what) + " (" + code + ")";
    if (length > 0 && buffer) {
        std::string text = utf8Of(buffer, (int) length);
        while (!text.empty() && (text.back() == '\r' || text.back() == '\n' || text.back() == ' ')) text.pop_back();
        if (!text.empty()) result += ": " + text;
        LocalFree(buffer);
    }
    return result;
}

/** COM инициализируется в каждом потоке, который обращается к WASAPI. */
thread_local bool t_comInitialized = false;

void ensureCom() {
    if (t_comInitialized) return;
    CoInitializeEx(nullptr, COINIT_MULTITHREADED);
    t_comInitialized = true;
}

int formatBytes(int format) {
    return format == FORMAT_S16 ? 2 : 4;
}

DWORD channelMask(int channels) {
    switch (channels) {
        case 1: return 0x4;    // SPEAKER_MONO
        case 2: return 0x3;    // SPEAKER_STEREO
        case 4: return 0x33;   // SPEAKER_QUAD
        case 6: return 0x3F;   // SPEAKER_5POINT1
        case 8: return 0x63F;  // SPEAKER_7POINT1
        default: return 0x3;
    }
}

/** Формат потока: 24 бита едут в 32-битном контейнере (wValidBitsPerSample = 24). */
void makeWaveFormat(WAVEFORMATEXTENSIBLE* wfx, int rate, int channels, int format) {
    ZeroMemory(wfx, sizeof(*wfx));
    const WORD bits = format == FORMAT_S16 ? 16 : 32;
    wfx->Format.wFormatTag = WAVE_FORMAT_EXTENSIBLE;
    wfx->Format.nChannels = (WORD) channels;
    wfx->Format.nSamplesPerSec = (DWORD) rate;
    wfx->Format.wBitsPerSample = bits;
    wfx->Format.nBlockAlign = (WORD) (channels * (bits / 8));
    wfx->Format.nAvgBytesPerSec = (DWORD) rate * wfx->Format.nBlockAlign;
    wfx->Format.cbSize = sizeof(WAVEFORMATEXTENSIBLE) - sizeof(WAVEFORMATEX);
    wfx->dwChannelMask = channelMask(channels);
    wfx->Samples.wValidBitsPerSample = format == FORMAT_S24 ? 24 : bits;
    wfx->SubFormat = format == FORMAT_F32 ? SUBTYPE_IEEE_FLOAT : SUBTYPE_PCM;
}

std::wstring toLower(std::wstring text) {
    if (!text.empty()) CharLowerBuffW(&text[0], (DWORD) text.size());
    return text;
}

std::wstring encodeDevice(const std::wstring& id, const std::wstring& name, int kind, int flags, unsigned int minRate,
                          unsigned int maxRate, unsigned int minChannels, unsigned int maxChannels) {
    std::wstring entry = id;
    for (const std::wstring& field : {name, std::to_wstring(kind), std::to_wstring(flags), std::to_wstring(minRate),
                                      std::to_wstring(maxRate), std::to_wstring(minChannels),
                                      std::to_wstring(maxChannels)}) {
        entry += FIELD_SEPARATOR;
        entry += field;
    }
    return entry;
}

/** Modified UTF-8 (его ждёт JNI NewStringUTF): каждый unit UTF-16 кодируется отдельно. */
std::string toModifiedUtf8(const std::wstring& text) {
    std::string out;
    for (wchar_t wc : text) {
        const unsigned int c = (unsigned int) wc;
        if (c == 0) {
            out += (char) 0xC0;
            out += (char) 0x80;
        } else if (c < 0x80) {
            out += (char) c;
        } else if (c < 0x800) {
            out += (char) (0xC0 | (c >> 6));
            out += (char) (0x80 | (c & 0x3F));
        } else {
            out += (char) (0xE0 | (c >> 12));
            out += (char) (0x80 | ((c >> 6) & 0x3F));
            out += (char) (0x80 | (c & 0x3F));
        }
    }
    return out;
}

/** Открытый поток вывода; указатель на него передаётся в Java как long. */
struct Stream {
    IAudioClient* client = nullptr;
    IAudioRenderClient* render = nullptr;
    HANDLE event = nullptr;
    UINT32 bufferFrames = 0;
    UINT32 periodFrames = 0;
    unsigned int rate = 0;
    int channels = 0;
    int format = FORMAT_F32;
    int frameBytes = 0;
    bool exclusive = false;
    bool running = false;
    // событийный буфер: периоды в полёте, момент последнего события и ожидание перед GetBuffer
    UINT32 bufferedPeriods = 0;
    LONGLONG periodStartQpc = 0;
    bool waitForEvent = false;
    // запись, пауза и сброс приходят из разных потоков Java
    std::mutex mutex;
};

LONGLONG queryCounter() {
    LARGE_INTEGER now;
    QueryPerformanceCounter(&now);
    return now.QuadPart;
}

bool startStream(Stream* stream, std::string* error) {
    if (stream->running) return true;
    const HRESULT hr = stream->client->Start();
    if (FAILED(hr)) {
        *error = lastErrorText("Не удалось запустить воспроизведение", hr);
        return false;
    }
    stream->running = true;
    stream->periodStartQpc = queryCounter();
    return true;
}

void stopStream(Stream* stream) {
    if (!stream->running || !stream->client) return;
    stream->client->Stop();
    stream->running = false;
}

void releaseStream(Stream* stream) {
    stopStream(stream);
    if (stream->client) {
        stream->client->Release();
        stream->client = nullptr;
    }
    if (stream->render) {
        stream->render->Release();
        stream->render = nullptr;
    }
    if (stream->event) {
        CloseHandle(stream->event);
        stream->event = nullptr;
    }
}

/** Кадры, которые устройство примет прямо сейчас (в exclusive — один целый пакет за событие). */
HRESULT writableFrames(Stream* stream, UINT32* frames) {
    if (stream->exclusive) {
        *frames = stream->bufferFrames;
        return S_OK;
    }
    UINT32 padding = 0;
    const HRESULT hr = stream->client->GetCurrentPadding(&padding);
    if (FAILED(hr)) return hr;
    *frames = stream->bufferFrames > padding ? stream->bufferFrames - padding : 0;
    return S_OK;
}

/**
 * Пишет один пакет: сколько устройство примет, но не больше [frames] кадров из [bytes].
 * В [done] добавляет число записанных кадров; false — ошибка (текст в [error]).
 */
bool writePacket(Stream* stream, const jbyte* bytes, jint offset, UINT32 frames, UINT32* done,
                  std::string* error) {
    UINT32 available = 0;
    HRESULT hr = writableFrames(stream, &available);
    if (FAILED(hr)) {
        *error = lastErrorText("Ошибка записи в устройство вывода", hr);
        return false;
    }
    if (available == 0) return true;
    const UINT32 chunk = available < frames ? available : frames;
    // в эксклюзивном буфере пакет обязан быть целым: недостающее до периода добивается тишиной
    const UINT32 packet = stream->exclusive ? available : chunk;
    BYTE* buffer = nullptr;
    hr = stream->render->GetBuffer(packet, &buffer);
    if (FAILED(hr) || !buffer) {
        *error = lastErrorText("Не удалось получить буфер устройства", hr);
        return false;
    }
    const size_t count = (size_t) chunk * (size_t) stream->frameBytes;
    memcpy(buffer, bytes + offset, count);
    if (packet > chunk) memset(buffer + count, 0, (size_t) (packet - chunk) * (size_t) stream->frameBytes);
    hr = stream->render->ReleaseBuffer(packet, 0);
    if (FAILED(hr)) {
        *error = lastErrorText("Ошибка записи в устройство вывода", hr);
        return false;
    }
    *done += chunk;
    if (stream->exclusive) stream->bufferedPeriods++;
    return true;
}

/** Строковое свойство устройства (имя, перечислитель шины). */
std::wstring readStringValue(IPropertyStore* props, REFPROPERTYKEY key) {
    PROPVARIANT value;
    PropVariantInit(&value);
    std::wstring result;
    if (props && SUCCEEDED(props->GetValue(key, &value))) {
        if (value.vt == VT_LPWSTR && value.pwszVal) result = value.pwszVal;
        PropVariantClear(&value);
    }
    return result;
}

/** Тип физического выхода — им классифицируется устройство в списке Hi-Fi. */
int classifyKind(const std::wstring& enumeratorName, const std::wstring& friendlyName) {
    const std::wstring enumerator = toLower(enumeratorName);
    const std::wstring name = toLower(friendlyName);
    if (enumerator.rfind(L"usb", 0) == 0 || name.find(L"usb") != std::wstring::npos) return KIND_USB;
    if (enumerator.find(L"bth") != std::wstring::npos || name.find(L"bluetooth") != std::wstring::npos) {
        return KIND_BLUETOOTH;
    }
    if (name.find(L"hdmi") != std::wstring::npos || name.find(L"displayport") != std::wstring::npos ||
        name.find(L"nvidia") != std::wstring::npos || name.find(L"spdif") != std::wstring::npos) {
        return KIND_HDMI;
    }
    if (name.find(L"headphone") != std::wstring::npos || name.find(L"наушник") != std::wstring::npos ||
        name.find(L"line") != std::wstring::npos || name.find(L"линейн") != std::wstring::npos) {
        return KIND_WIRED;
    }
    return KIND_INTERNAL;
}

/**
 * Возможности устройства: форматы и диапазон частот эксклюзивного режима. Частоты
 * перебираются на 16-битном стерео — его поддерживает каждый ЦАП.
 */
void probeCapabilities(IAudioClient* client, int* flags, unsigned int* minRate, unsigned int* maxRate,
                       unsigned int* minChannels, unsigned int* maxChannels) {
    *minRate = 0;
    *maxRate = 0;
    *minChannels = 1;
    *maxChannels = 2;
    // в общем режиме поток к формату микшера приводит сама Windows
    *flags |= FLAG_S16 | FLAG_S24 | FLAG_S32 | FLAG_F32;
    bool anyExclusive = false;
    const int formats[4] = {FORMAT_S16, FORMAT_S24, FORMAT_S32, FORMAT_F32};
    for (int format : formats) {
        WAVEFORMATEXTENSIBLE wfx;
        makeWaveFormat(&wfx, 48000, 2, format);
        WAVEFORMATEX* closest = nullptr;
        const HRESULT hr = client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, &wfx.Format, &closest);
        if (closest) CoTaskMemFree(closest);
        if (hr != S_OK) continue;
        anyExclusive = true;
        *flags |= format == FORMAT_S16 ? FLAG_S16 : format == FORMAT_S24 ? FLAG_S24
                                              : format == FORMAT_S32 ? FLAG_S32 : FLAG_F32;
    }
    const int rates[8] = {44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000};
    for (int rate : rates) {
        WAVEFORMATEXTENSIBLE wfx;
        makeWaveFormat(&wfx, rate, 2, FORMAT_S16);
        WAVEFORMATEX* closest = nullptr;
        const HRESULT hr = client->IsFormatSupported(AUDCLNT_SHAREMODE_EXCLUSIVE, &wfx.Format, &closest);
        if (closest) CoTaskMemFree(closest);
        if (hr != S_OK) continue;
        if (*minRate == 0) *minRate = (unsigned int) rate;
        *maxRate = (unsigned int) rate;
    }
    if (anyExclusive) *flags |= FLAG_DIRECT;
    if (*maxRate == 0) {
        *minRate = 8000;
        *maxRate = 192000;
    }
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
 * Перечисляет активные устройства вывода. Поля записи разделены U+0001:
 * id, name, kind, flags, minRate, maxRate, minChannels, maxChannels.
 * flags: биты форматов — эксклюзивный режим; FLAG_DIRECT — эксклюзивный режим доступен;
 * FLAG_DEFAULT — устройство вывода по умолчанию.
 */
JNIEXPORT jobjectArray JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nListDevices(JNIEnv* env, jobject) {
    ensureCom();
    std::vector<std::string> entries;
    jclass stringClass = env->FindClass("java/lang/String");

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_BAKA_MMDEVICE_ENUMERATOR, nullptr, CLSCTX_ALL, IID_BAKA_IMMDEVICE_ENUMERATOR,
                                  reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || !enumerator) {
        setError(lastErrorText("Не удалось создать перечислитель аудиоустройств", hr));
        return env->NewObjectArray(0, stringClass, nullptr);
    }

    std::wstring defaultId;
    IMMDevice* defaultDevice = nullptr;
    if (SUCCEEDED(enumerator->GetDefaultAudioEndpoint(eRender, eConsole, &defaultDevice)) && defaultDevice) {
        LPWSTR rawId = nullptr;
        if (SUCCEEDED(defaultDevice->GetId(&rawId)) && rawId) {
            defaultId = rawId;
            CoTaskMemFree(rawId);
        }
        defaultDevice->Release();
    }

    IMMDeviceCollection* collection = nullptr;
    UINT count = 0;
    if (SUCCEEDED(enumerator->EnumAudioEndpoints(eRender, DEVICE_STATE_ACTIVE, &collection)) && collection) {
        collection->GetCount(&count);
    }
    for (UINT i = 0; i < count; i++) {
        IMMDevice* device = nullptr;
        if (FAILED(collection->Item(i, &device)) || !device) continue;

        std::wstring id;
        LPWSTR rawId = nullptr;
        if (SUCCEEDED(device->GetId(&rawId)) && rawId) {
            id = rawId;
            CoTaskMemFree(rawId);
        }
        std::wstring friendlyName;
        std::wstring busName;
        IPropertyStore* props = nullptr;
        if (SUCCEEDED(device->OpenPropertyStore(STGM_READ, &props)) && props) {
            friendlyName = readStringValue(props, PKEY_DEVICE_FRIENDLY_NAME);
            busName = readStringValue(props, PKEY_DEVICE_ENUMERATOR_NAME);
            props->Release();
        }

        int flags = 0;
        unsigned int minRate = 0, maxRate = 0, minChannels = 1, maxChannels = 2;
        IAudioClient* client = nullptr;
        if (SUCCEEDED(device->Activate(IID_BAKA_AUDIOCLIENT, CLSCTX_ALL, nullptr,
                                       reinterpret_cast<void**>(&client))) && client) {
            probeCapabilities(client, &flags, &minRate, &maxRate, &minChannels, &maxChannels);
            client->Release();
        }
        if (!defaultId.empty() && id == defaultId) flags |= FLAG_DEFAULT;
        if (friendlyName.empty()) friendlyName = id;
        entries.push_back(toModifiedUtf8(encodeDevice(
            id, friendlyName, classifyKind(busName, friendlyName), flags, minRate, maxRate, minChannels,
            maxChannels)));
        device->Release();
    }
    if (collection) collection->Release();
    enumerator->Release();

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
    ensureCom();
    const jsize idLength = deviceId ? env->GetStringLength(deviceId) : 0;
    std::wstring id(idLength, L'\0');
    if (idLength > 0) env->GetStringRegion(deviceId, 0, idLength, reinterpret_cast<jchar*>(&id[0]));

    IMMDeviceEnumerator* enumerator = nullptr;
    HRESULT hr = CoCreateInstance(CLSID_BAKA_MMDEVICE_ENUMERATOR, nullptr, CLSCTX_ALL, IID_BAKA_IMMDEVICE_ENUMERATOR,
                                  reinterpret_cast<void**>(&enumerator));
    if (FAILED(hr) || !enumerator) {
        setError(lastErrorText("Не удалось создать перечислитель аудиоустройств", hr));
        return 0;
    }
    IMMDevice* device = nullptr;
    hr = id.empty() ? enumerator->GetDefaultAudioEndpoint(eRender, eConsole, &device)
                    : enumerator->GetDevice(id.c_str(), &device);
    enumerator->Release();
    if (FAILED(hr) || !device) {
        setError(lastErrorText("Устройство вывода не найдено", hr));
        return 0;
    }

    Stream* stream = new Stream();
    stream->rate = sampleRate > 0 ? (unsigned int) sampleRate : 48000;
    stream->channels = channels > 0 ? channels : 2;
    stream->format = format;
    stream->frameBytes = formatBytes(format) * stream->channels;
    stream->exclusive = direct == JNI_TRUE;

    WAVEFORMATEXTENSIBLE wfx;
    // в общем режиме поток к формату системного микшера приводит сама Windows; 24 бита идут
    // как полный 32-битный отсчёт (данные те же, а преобразователю не нужны «недействующие» биты)
    const int wireFormat = (stream->exclusive || format != FORMAT_S24) ? format : FORMAT_S32;
    makeWaveFormat(&wfx, (int) stream->rate, stream->channels, wireFormat);
    UINT32 requestedFrames = bufferFrames > 0 ? (UINT32) bufferFrames : 960;
    UINT32 packetFrames = periodFrames > 0 ? (UINT32) periodFrames : 480;
    DWORD streamFlags = AUDCLNT_STREAMFLAGS_EVENTCALLBACK;
    // общий режим: поток приводит к формату системного микшера сама Windows
    if (!stream->exclusive) streamFlags |= AUDCLNT_STREAMFLAGS_AUTOCONVERTPCM | AUDCLNT_STREAMFLAGS_SRC_DEFAULT_QUALITY;

    // В общем режиме расписание задаёт движок Windows, и периодичность обязана быть нулевой.
    // Эксклюзивный событийный буфер — «пинг-понг» из двух равных пакетов, и периодичность обязана
    // равняться длительности буфера; если она не кратна периоду устройства, Initialize отвечает
    // AUDCLNT_E_BUFFER_SIZE_NOT_ALIGNED, и поток открывается заново с выровненным размером пакета.
    for (int attempt = 0; attempt < 2; attempt++) {
        const UINT32 framesWanted = stream->exclusive ? packetFrames : requestedFrames;
        const REFERENCE_TIME duration =
            (REFERENCE_TIME)((double) framesWanted * 10000000.0 / (double) stream->rate + 0.5);
        const REFERENCE_TIME periodicity = stream->exclusive ? duration : 0;
        hr = device->Activate(IID_BAKA_AUDIOCLIENT, CLSCTX_ALL, nullptr, reinterpret_cast<void**>(&stream->client));
        if (SUCCEEDED(hr) && stream->client) {
            hr = stream->client->Initialize(
                stream->exclusive ? AUDCLNT_SHAREMODE_EXCLUSIVE : AUDCLNT_SHAREMODE_SHARED, streamFlags,
                duration, periodicity, &wfx.Format, nullptr);
        } else {
            stream->client = nullptr;
        }
        if (hr != HR_BUFFER_SIZE_NOT_ALIGNED || attempt == 1) break;
        UINT32 alignedFrames = 0;
        if (FAILED(stream->client->GetBufferSize(&alignedFrames)) || alignedFrames == 0) break;
        packetFrames = alignedFrames;
        stream->client->Release();
        stream->client = nullptr;
    }
    device->Release();
    if (FAILED(hr) || !stream->client) {
        releaseStream(stream);
        delete stream;
        setError(lastErrorText("Устройство не поддерживает запрошенный формат", hr));
        return 0;
    }

    if (FAILED(stream->client->GetBufferSize(&stream->bufferFrames)) || stream->bufferFrames == 0) {
        releaseStream(stream);
        delete stream;
        setError("Не удалось определить размер буфера устройства");
        return 0;
    }
    // событийный эксклюзивный буфер — «пинг-понг» из двух равных пакетов: за одно событие пишется один целиком
    stream->periodFrames = stream->exclusive ? stream->bufferFrames : packetFrames;
    if (stream->periodFrames == 0) stream->periodFrames = 1;

    stream->event = CreateEventW(nullptr, FALSE, FALSE, nullptr);
    hr = stream->event ? stream->client->SetEventHandle(stream->event) : E_FAIL;
    if (SUCCEEDED(hr)) {
        hr = stream->client->GetService(IID_BAKA_AUDIORENDERCLIENT, reinterpret_cast<void**>(&stream->render));
    }
    if (FAILED(hr) || !stream->render) {
        releaseStream(stream);
        delete stream;
        setError(lastErrorText("Не удалось получить доступ к буферу устройства", hr));
        return 0;
    }
    return (jlong) (intptr_t) stream;
}

/**
 * Блокирующая запись: один цикл «событие → буфер». Возвращает число принятых кадров
 * (может быть меньше запрошенного) либо -1 (причина — в nLastError).
 */
JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nWrite(JNIEnv* env, jobject, jlong handle, jbyteArray data,
                                                     jint offset, jint length) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return -1;
    std::lock_guard<std::mutex> lock(stream->mutex);
    const int frameBytes = stream->frameBytes;
    if (frameBytes <= 0 || length <= 0 || length % frameBytes != 0) return -1;
    const UINT32 frames = (UINT32) (length / frameBytes);

    if (!stream->client || !stream->render) {
        setError("Устройство вывода не открыто");
        return -1;
    }

    jbyte* bytes = env->GetByteArrayElements(data, nullptr);
    if (!bytes) return -1;
    std::string error;
    UINT32 done = 0;
    bool ok = true;
    // эксклюзивный событийный буфер («пинг-понг»): первая половина заполняется до запуска потока
    if (stream->exclusive && !stream->running) {
        ok = writePacket(stream, bytes, offset, frames, &done, &error);
    }
    if (ok) ok = startStream(stream, &error);
    // второй пакет устройство отдаёт только после события
    if (ok && stream->exclusive) stream->waitForEvent = true;
    while (ok && done < frames) {
        if (stream->waitForEvent) {
            const DWORD wait = WaitForSingleObject(stream->event, WRITE_WAIT_TIMEOUT_MS);
            if (wait != WAIT_OBJECT_0) {
                error = "Устройство вывода не отвечает";
                ok = false;
                break;
            }
            stream->waitForEvent = false;
            stream->periodStartQpc = queryCounter();
            // в эксклюзивном буфере событие означает: один пакет прозвучал
            if (stream->exclusive && stream->bufferedPeriods > 0) stream->bufferedPeriods--;
        }
        UINT32 available = 0;
        const HRESULT hr = writableFrames(stream, &available);
        if (FAILED(hr)) {
            error = lastErrorText("Ошибка записи в устройство вывода", hr);
            ok = false;
            break;
        }
        if (available == 0) {
            // движок ещё не освободил место: следующая попытка — после события
            stream->waitForEvent = true;
            continue;
        }
        ok = writePacket(
            stream, bytes, offset + (jint) ((size_t) done * (size_t) frameBytes), frames - done, &done, &error);
        // следующая порция пишется только после события: движок освобождает буфер периодами
        stream->waitForEvent = true;
        break;
    }
    env->ReleaseByteArrayElements(data, bytes, JNI_ABORT);
    if (!ok) {
        setError(error.empty() ? "Устройство вывода остановлено" : error);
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
    UINT32 frames = 0;
    if (FAILED(writableFrames(stream, &frames))) return 0;
    return (jint) frames;
}

/** Кадры, записанные в устройство, но ещё не прозвучавшие (задержка вывода). */
JNIEXPORT jint JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nDelayFrames(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return 0;
    std::lock_guard<std::mutex> lock(stream->mutex);
    if (!stream->running) return 0;
    if (!stream->exclusive) {
        UINT32 padding = 0;
        if (FAILED(stream->client->GetCurrentPadding(&padding))) return 0;
        return (jint) padding;
    }
    // в эксклюзивном буфере отдаёт только начало периода: вычитаем время, прошедшее с него
    LARGE_INTEGER frequency;
    QueryPerformanceFrequency(&frequency);
    const double elapsedFrames =
        (double) (queryCounter() - stream->periodStartQpc) * (double) stream->rate / (double) frequency.QuadPart;
    const double delay = (double) stream->bufferedPeriods * (double) stream->periodFrames - elapsedFrames;
    if (delay <= 0.0) return 0;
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

/** Пауза: drain = доиграть записанное, иначе остановить сразу (буфер сохраняется до возобновления). */
JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nPause(JNIEnv*, jobject, jlong handle, jboolean drain) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    std::lock_guard<std::mutex> lock(stream->mutex);
    if (drain == JNI_TRUE && stream->running) {
        if (stream->exclusive) {
            const UINT32 periods = stream->bufferedPeriods > 0 ? stream->bufferedPeriods : 1;
            Sleep((DWORD)((double) (periods * stream->periodFrames) * 1000.0 / (double) stream->rate) + 1);
        } else {
            UINT32 padding = 1;
            for (int i = 0; i < 300 && padding > 0; i++) {
                if (FAILED(stream->client->GetCurrentPadding(&padding))) break;
                if (padding > 0) Sleep(10);
            }
        }
    }
    stopStream(stream);
}

/** Сбрасывает непрозвучавшее; воспроизведение возобновится со следующей записью. */
JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nFlush(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    std::lock_guard<std::mutex> lock(stream->mutex);
    stopStream(stream);
    stream->client->Reset();
    stream->bufferedPeriods = 0;
    stream->waitForEvent = false;
}

JNIEXPORT void JNICALL
Java_com_myplayer_app_audio_NativeAudioBridge_nClose(JNIEnv*, jobject, jlong handle) {
    Stream* stream = (Stream*) (intptr_t) handle;
    if (!stream) return;
    std::lock_guard<std::mutex> lock(stream->mutex);
    releaseStream(stream);
    delete stream;
}

}  // extern "C"
