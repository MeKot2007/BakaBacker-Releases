package coil.compose

import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.painter.Painter
import coil.request.ErrorResult
import coil.request.SuccessResult

/** Альфа по умолчанию для AsyncImage (аналог coil.compose.DefaultAlpha). */
val DefaultAlpha: Float = 1.0f

/** Качество фильтрации по умолчанию (как DefaultFilterQuality в Coil 2). */
val DefaultFilterQuality: FilterQuality = FilterQuality.Low

/**
 * Держатель состояния загрузки AsyncImage (аналог coil.compose.AsyncImagePainter из Coil 2).
 * AsyncImage создаёт экземпляр и обновляет [state] по ходу загрузки.
 */
class AsyncImagePainter internal constructor() {

    /** Текущее состояние загрузки. */
    var state: State = State.Empty
        internal set

    /** Состояние загрузки: [Empty] / [Loading] / [Success] / [Error]. */
    sealed class State {

        /** Загрузка ещё не началась. */
        object Empty : State()

        /** Изображение загружается; [painter] — что рисовать, пока оно не готово. */
        class Loading(val painter: Painter?) : State()

        /** Загрузка успешна; [painter] может быть null, если painter строится в композиции (вектор). */
        class Success(val result: SuccessResult, val painter: Painter?) : State()

        /** Загрузка не удалась; [painter] — painter ошибки (error/fallback). */
        class Error(val result: ErrorResult, val painter: Painter?) : State()
    }

    companion object {
        /** Преобразование по умолчанию: состояние без изменений. */
        val DefaultTransform: (State) -> State = { it }
    }
}
