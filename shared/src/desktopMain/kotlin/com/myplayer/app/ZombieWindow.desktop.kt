package com.myplayer.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.window.WindowPlacement
import java.awt.Frame
import java.awt.GraphicsDevice
import java.awt.GraphicsEnvironment
import java.awt.KeyboardFocusManager
import java.awt.Point
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap
import javax.swing.SwingUtilities

private class WindowRef(
    var window: ComposeWindow? = null,
    @Volatile var desiredFullscreen: Boolean = false
)

private fun findCurrentComposeWindow(): ComposeWindow? {
    if (GraphicsEnvironment.isHeadless()) return null
    val active = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? ComposeWindow
    if (active != null && active.isDisplayable) return active
    val windows = Window.getWindows().filterIsInstance<ComposeWindow>().filter { it.isDisplayable }
    return windows.firstOrNull { it.isShowing && it.isActive }
        ?: windows.firstOrNull { it.isShowing }
        ?: windows.firstOrNull()
}

@Composable
internal actual fun ZombieWindowEffect(
    fullscreen: Boolean,
    active: Boolean,
    onBackgrounded: () -> Unit
) {
    @Suppress("UNUSED_EXPRESSION")
    onBackgrounded
    if (GraphicsEnvironment.isHeadless()) return
    val ref = remember { WindowRef() }
    val wantFullscreen = fullscreen && active

    DisposableEffect(wantFullscreen) {
        ref.desiredFullscreen = wantFullscreen
        // Всегда откладываем через invokeLater: DisposableEffect выполняется внутри
        // SkiaLayer.update (пока открыт PictureRecorder), и синхронный SetWindowPos/WM_SIZE
        // вызывает реэнтерантную перерисовку и падение skiko-windows-x64.dll.
        postOnEdt {
            if (ref.desiredFullscreen) {
                val window = ref.window?.takeIf { it.isDisplayable } ?: findCurrentComposeWindow()
                if (window != null) {
                    ref.window = window
                    ZombieFullscreenHost.enter(window)
                }
            } else {
                val window = ref.window ?: findCurrentComposeWindow()
                if (window != null) {
                    ZombieFullscreenHost.exit(window)
                }
            }
        }
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            ref.desiredFullscreen = false
            val window = ref.window
            if (window != null) {
                postOnEdt {
                    ZombieFullscreenHost.exit(window)
                }
            }
        }
    }
}

internal actual fun Modifier.zombieArenaCursor(hidden: Boolean): Modifier {
    if (!hidden) return this
    return pointerHoverIcon(transparentArenaPointerIcon ?: return this)
}

private val transparentArenaPointerIcon: PointerIcon? by lazy {
    if (GraphicsEnvironment.isHeadless()) return@lazy null
    runCatching {
        val toolkit = Toolkit.getDefaultToolkit()
        val best = toolkit.getBestCursorSize(16, 16)
        val width = best.width.takeIf { it > 0 } ?: 16
        val height = best.height.takeIf { it > 0 } ?: 16
        val blankImage = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val cursor = toolkit.createCustomCursor(blankImage, Point(0, 0), "zombie_arena_hidden_cursor")
        PointerIcon(cursor)
    }.getOrNull()
}

private fun postOnEdt(block: () -> Unit) {
    SwingUtilities.invokeLater { runCatching(block) }
}

private object ZombieFullscreenHost {
    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

    private enum class Backend {
        WIN32_BORDERLESS,
        AWT_DEVICE,
        COMPOSE_PLACEMENT
    }

    private data class SavedWindowState(
        val backend: Backend,
        val bounds: Rectangle,
        val extendedState: Int,
        val wasMaximized: Boolean,
        val placement: WindowPlacement,
        val device: GraphicsDevice?,
        val win32State: Win32SavedState?,
        val focusListener: WindowAdapter? = null
    )

    private val savedStates = WeakHashMap<ComposeWindow, SavedWindowState>()

    fun enter(window: ComposeWindow) {
        if (GraphicsEnvironment.isHeadless() || !window.isDisplayable) return
        if (savedStates.containsKey(window)) return

        val extendedState = window.extendedState
        val wasMaximized = (extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH ||
            window.placement == WindowPlacement.Maximized
        val bounds = Rectangle(window.bounds)
        val placement = window.placement
        val device = window.graphicsConfiguration?.device

        // На Windows снимаем рамки/заголовок через Win32 HWND без window.dispose():
        // ComponentHost отслеживает windowClosed и завершает Activity при dispose().
        if (isWindows) {
            val win32State = Win32BorderlessFullscreen.enter(window)
            if (win32State != null) {
                val focusListener = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        postOnEdt {
                            if (savedStates.containsKey(window) && window.isDisplayable && window.isVisible) {
                                Win32BorderlessFullscreen.reassertMonitorBounds(window)
                            }
                        }
                    }
                }
                window.addWindowFocusListener(focusListener)
                savedStates[window] = SavedWindowState(
                    backend = Backend.WIN32_BORDERLESS,
                    bounds = bounds,
                    extendedState = extendedState,
                    wasMaximized = wasMaximized,
                    placement = placement,
                    device = device,
                    win32State = win32State,
                    focusListener = focusListener
                )
                return
            }
        }

        // Linux / macOS или резервный путь без JNA: нативный fullscreen текущего монитора без dispose().
        if (device != null && device.isFullScreenSupported) {
            if (extendedState and Frame.ICONIFIED != 0) {
                window.extendedState = extendedState and Frame.ICONIFIED.inv()
            }
            device.fullScreenWindow = window
            window.revalidate()
            window.repaint()
            if (window.isVisible) {
                window.toFront()
                window.requestFocus()
            }
            savedStates[window] = SavedWindowState(
                backend = Backend.AWT_DEVICE,
                bounds = bounds,
                extendedState = extendedState,
                wasMaximized = wasMaximized,
                placement = placement,
                device = device,
                win32State = null
            )
            return
        }

        window.placement = WindowPlacement.Fullscreen
        window.revalidate()
        window.repaint()
        if (window.isVisible) {
            window.toFront()
            window.requestFocus()
        }
        savedStates[window] = SavedWindowState(
            backend = Backend.COMPOSE_PLACEMENT,
            bounds = bounds,
            extendedState = extendedState,
            wasMaximized = wasMaximized,
            placement = placement,
            device = device,
            win32State = null
        )
    }

    fun exit(window: ComposeWindow) {
        val saved = savedStates.remove(window) ?: return
        saved.focusListener?.let { runCatching { window.removeWindowFocusListener(it) } }
        if (GraphicsEnvironment.isHeadless() || !window.isDisplayable) return

        when (saved.backend) {
            Backend.WIN32_BORDERLESS -> {
                val win32State = saved.win32State
                if (win32State != null) {
                    Win32BorderlessFullscreen.exit(window, win32State, saved.bounds, saved.extendedState, saved.wasMaximized)
                } else {
                    restoreAwtGeometry(window, saved)
                }
            }
            Backend.AWT_DEVICE -> {
                if (saved.device?.fullScreenWindow === window) {
                    saved.device.fullScreenWindow = null
                }
                val currentDevice = window.graphicsConfiguration?.device
                if (currentDevice != null && currentDevice !== saved.device && currentDevice.fullScreenWindow === window) {
                    currentDevice.fullScreenWindow = null
                }
                restoreAwtGeometry(window, saved)
            }
            Backend.COMPOSE_PLACEMENT -> {
                if (window.placement == WindowPlacement.Fullscreen) {
                    window.placement = if (saved.wasMaximized) WindowPlacement.Maximized else WindowPlacement.Floating
                }
                restoreAwtGeometry(window, saved)
            }
        }
    }

    private fun restoreAwtGeometry(window: ComposeWindow, saved: SavedWindowState) {
        if (saved.wasMaximized) {
            if (window.graphicsConfiguration?.device !== saved.device) {
                window.setLocation(saved.bounds.x, saved.bounds.y)
            }
            window.extendedState = saved.extendedState
            if (window.placement != WindowPlacement.Maximized) {
                window.placement = WindowPlacement.Maximized
            }
        } else {
            val normalState = saved.extendedState and Frame.MAXIMIZED_BOTH.inv()
            window.extendedState = normalState
            if (window.placement != WindowPlacement.Floating) {
                window.placement = WindowPlacement.Floating
            }
            window.bounds = saved.bounds
        }
        window.revalidate()
        window.repaint()
    }
}

private data class Win32SavedState(
    val style: Int,
    val exStyle: Int,
    val placement: Any?
)

/**
 * Безрамочный полноэкранный режим на Windows поверх живого HWND через JNA (подключается
 * рефлексией, чтобы файл компилировался одинаково и в Desktop, и в Releases без jna-platform).
 */
private object Win32BorderlessFullscreen {
    private const val GWL_STYLE = -16
    private const val GWL_EXSTYLE = -20
    private const val WS_OVERLAPPEDWINDOW = 0x00CF0000
    private const val WS_MAXIMIZE = 0x01000000
    private const val WS_MINIMIZE = 0x20000000
    private const val WS_EX_DLGMODALFRAME = 0x00000001
    private const val WS_EX_WINDOWEDGE = 0x00000100
    private const val WS_EX_CLIENTEDGE = 0x00000200
    private const val WS_EX_STATICEDGE = 0x00020000
    private const val MONITOR_DEFAULTTONEAREST = 2
    private const val SWP_NOSIZE = 0x0001
    private const val SWP_NOMOVE = 0x0002
    private const val SWP_NOZORDER = 0x0004
    private const val SWP_NOACTIVATE = 0x0010
    private const val SWP_FRAMECHANGED = 0x0020
    private const val SWP_NOOWNERZORDER = 0x0200
    private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
    private const val DWMWCP_DEFAULT = 0
    private const val DWMWCP_DONOTROUND = 1

    private fun setWin11CornerPreference(hwnd: Any, preference: Int) {
        runCatching {
            val pointerClass = Class.forName("com.sun.jna.Pointer")
            val intByRefClass = Class.forName("com.sun.jna.ptr.IntByReference")
            val nativeLibClass = Class.forName("com.sun.jna.NativeLibrary")
            val lib = nativeLibClass.getMethod("getInstance", String::class.java).invoke(null, "dwmapi") ?: return@runCatching
            val fn = nativeLibClass.getMethod("getFunction", String::class.java).invoke(lib, "DwmSetWindowAttribute") ?: return@runCatching
            val invokeInt = fn.javaClass.getMethod("invokeInt", Array<Any>::class.java)
            val hwndPtr = hwnd.javaClass.getMethod("getPointer").invoke(hwnd)
            val prefRef = intByRefClass.getConstructor(Int::class.javaPrimitiveType).newInstance(preference)
            val prefPtr = intByRefClass.getMethod("getPointer").invoke(prefRef)
            if (pointerClass.isInstance(hwndPtr) && pointerClass.isInstance(prefPtr)) {
                invokeInt.invoke(fn, arrayOf<Any>(hwndPtr, DWMWA_WINDOW_CORNER_PREFERENCE, prefPtr, 4))
            }
        }
    }

    fun reassertMonitorBounds(window: ComposeWindow) {
        val api = bindings ?: return
        runCatching {
            val pointer = api.getWindowPointer.invoke(null, window) ?: return@runCatching
            val hwnd = api.hwndCtor.newInstance(pointer)
            val hMonitor = api.monitorFromWindow.invoke(api.user32, hwnd, MONITOR_DEFAULTTONEAREST) ?: return@runCatching
            val monitorInfo = api.monitorInfoCtor.newInstance()
            val monitorSize = (api.structureSize.invoke(monitorInfo) as? Int) ?: return@runCatching
            api.monitorCbSizeField.setInt(monitorInfo, monitorSize)
            if (!isWinBoolTrue(api, api.getMonitorInfo.invoke(api.user32, hMonitor, monitorInfo))) return@runCatching
            val rect = api.monitorRcMonitorField.get(monitorInfo) ?: return@runCatching
            val left = api.rectLeftField.getInt(rect)
            val top = api.rectTopField.getInt(rect)
            val width = api.rectRightField.getInt(rect) - left
            val height = api.rectBottomField.getInt(rect) - top
            if (width <= 0 || height <= 0) return@runCatching
            setWin11CornerPreference(hwnd, DWMWCP_DONOTROUND)
            api.setWindowPos.invoke(
                api.user32,
                hwnd,
                api.hwndTop,
                left,
                top,
                width,
                height,
                SWP_NOOWNERZORDER or SWP_FRAMECHANGED
            )
            window.revalidate()
            window.repaint()
        }
    }

    private class Bindings(
        val getWindowPointer: Method,
        val hwndCtor: Constructor<*>,
        val hwndTop: Any,
        val user32: Any,
        val getWindowLong: Method,
        val setWindowLong: Method,
        val getWindowPlacement: Method,
        val setWindowPlacement: Method,
        val monitorFromWindow: Method,
        val getMonitorInfo: Method,
        val setWindowPos: Method,
        val windowPlacementCtor: Constructor<*>,
        val placementLengthField: Field,
        val monitorInfoCtor: Constructor<*>,
        val monitorCbSizeField: Field,
        val monitorRcMonitorField: Field,
        val rectLeftField: Field,
        val rectTopField: Field,
        val rectRightField: Field,
        val rectBottomField: Field,
        val structureSize: Method,
        val boolValue: Method
    )

    private val bindings: Bindings? by lazy {
        runCatching {
            val nativeClass = Class.forName("com.sun.jna.Native")
            val pointerClass = Class.forName("com.sun.jna.Pointer")
            val user32Class = Class.forName("com.sun.jna.platform.win32.User32")
            val hwndClass = Class.forName("com.sun.jna.platform.win32.WinDef\$HWND")
            val boolClass = Class.forName("com.sun.jna.platform.win32.WinDef\$BOOL")
            val rectClass = Class.forName("com.sun.jna.platform.win32.WinDef\$RECT")
            val hmonitorClass = Class.forName("com.sun.jna.platform.win32.WinUser\$HMONITOR")
            val monitorInfoClass = Class.forName("com.sun.jna.platform.win32.WinUser\$MONITORINFO")
            val placementClass = Class.forName("com.sun.jna.platform.win32.WinUser\$WINDOWPLACEMENT")
            val structureClass = Class.forName("com.sun.jna.Structure")

            val createConstant = pointerClass.getMethod("createConstant", Long::class.javaPrimitiveType)
            val hwndCtor = hwndClass.getConstructor(pointerClass)
            val hwndTop = hwndCtor.newInstance(createConstant.invoke(null, 0L))
            val user32 = user32Class.getField("INSTANCE").get(null) ?: return@runCatching null

            Bindings(
                getWindowPointer = nativeClass.getMethod("getWindowPointer", Window::class.java),
                hwndCtor = hwndCtor,
                hwndTop = hwndTop,
                user32 = user32,
                getWindowLong = user32Class.getMethod("GetWindowLong", hwndClass, Int::class.javaPrimitiveType),
                setWindowLong = user32Class.getMethod(
                    "SetWindowLong",
                    hwndClass,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ),
                getWindowPlacement = user32Class.getMethod("GetWindowPlacement", hwndClass, placementClass),
                setWindowPlacement = user32Class.getMethod("SetWindowPlacement", hwndClass, placementClass),
                monitorFromWindow = user32Class.getMethod("MonitorFromWindow", hwndClass, Int::class.javaPrimitiveType),
                getMonitorInfo = user32Class.getMethod("GetMonitorInfo", hmonitorClass, monitorInfoClass),
                setWindowPos = user32Class.getMethod(
                    "SetWindowPos",
                    hwndClass,
                    hwndClass,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                ),
                windowPlacementCtor = placementClass.getConstructor(),
                placementLengthField = placementClass.getField("length"),
                monitorInfoCtor = monitorInfoClass.getConstructor(),
                monitorCbSizeField = monitorInfoClass.getField("cbSize"),
                monitorRcMonitorField = monitorInfoClass.getField("rcMonitor"),
                rectLeftField = rectClass.getField("left"),
                rectTopField = rectClass.getField("top"),
                rectRightField = rectClass.getField("right"),
                rectBottomField = rectClass.getField("bottom"),
                structureSize = structureClass.getMethod("size"),
                boolValue = boolClass.getMethod("booleanValue")
            )
        }.getOrNull()
    }

    fun enter(window: ComposeWindow): Win32SavedState? {
        val api = bindings ?: return null
        return runCatching {
            val pointer = api.getWindowPointer.invoke(null, window) ?: return@runCatching null
            val hwnd = api.hwndCtor.newInstance(pointer)

            if (window.extendedState and Frame.ICONIFIED != 0) {
                window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
            }

            val style = (api.getWindowLong.invoke(api.user32, hwnd, GWL_STYLE) as? Int) ?: return@runCatching null
            val exStyle = (api.getWindowLong.invoke(api.user32, hwnd, GWL_EXSTYLE) as? Int) ?: return@runCatching null

            val placement = api.windowPlacementCtor.newInstance()
            val placementSize = (api.structureSize.invoke(placement) as? Int) ?: return@runCatching null
            api.placementLengthField.setInt(placement, placementSize)
            val savedPlacement = if (isWinBoolTrue(api, api.getWindowPlacement.invoke(api.user32, hwnd, placement))) {
                placement
            } else {
                null
            }

            val hMonitor = api.monitorFromWindow.invoke(api.user32, hwnd, MONITOR_DEFAULTTONEAREST)
                ?: return@runCatching null
            val monitorInfo = api.monitorInfoCtor.newInstance()
            val monitorSize = (api.structureSize.invoke(monitorInfo) as? Int) ?: return@runCatching null
            api.monitorCbSizeField.setInt(monitorInfo, monitorSize)
            if (!isWinBoolTrue(api, api.getMonitorInfo.invoke(api.user32, hMonitor, monitorInfo))) {
                return@runCatching null
            }

            val rect = api.monitorRcMonitorField.get(monitorInfo) ?: return@runCatching null
            val left = api.rectLeftField.getInt(rect)
            val top = api.rectTopField.getInt(rect)
            val width = api.rectRightField.getInt(rect) - left
            val height = api.rectBottomField.getInt(rect) - top
            if (width <= 0 || height <= 0) return@runCatching null

            val clearStyle = WS_OVERLAPPEDWINDOW or WS_MAXIMIZE or WS_MINIMIZE
            val clearExStyle = WS_EX_DLGMODALFRAME or WS_EX_WINDOWEDGE or WS_EX_CLIENTEDGE or WS_EX_STATICEDGE
            api.setWindowLong.invoke(api.user32, hwnd, GWL_STYLE, style and clearStyle.inv())
            api.setWindowLong.invoke(api.user32, hwnd, GWL_EXSTYLE, exStyle and clearExStyle.inv())
            setWin11CornerPreference(hwnd, DWMWCP_DONOTROUND)
            api.setWindowPos.invoke(
                api.user32,
                hwnd,
                api.hwndTop,
                left,
                top,
                width,
                height,
                SWP_NOOWNERZORDER or SWP_FRAMECHANGED
            )

            window.revalidate()
            window.repaint()
            if (window.isVisible) {
                window.toFront()
                window.requestFocus()
            }
            Win32SavedState(style = style, exStyle = exStyle, placement = savedPlacement)
        }.getOrNull()
    }

    fun exit(
        window: ComposeWindow,
        saved: Win32SavedState,
        savedBounds: Rectangle,
        savedExtendedState: Int,
        wasMaximized: Boolean
    ) {
        val api = bindings ?: return
        runCatching {
            val pointer = api.getWindowPointer.invoke(null, window) ?: return@runCatching
            val hwnd = api.hwndCtor.newInstance(pointer)

            api.setWindowLong.invoke(api.user32, hwnd, GWL_STYLE, saved.style)
            api.setWindowLong.invoke(api.user32, hwnd, GWL_EXSTYLE, saved.exStyle)
            setWin11CornerPreference(hwnd, DWMWCP_DEFAULT)

            if (window.isVisible) {
                if (saved.placement != null) {
                    api.setWindowPlacement.invoke(api.user32, hwnd, saved.placement)
                }
                api.setWindowPos.invoke(
                    api.user32,
                    hwnd,
                    null,
                    0,
                    0,
                    0,
                    0,
                    SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_FRAMECHANGED
                )
                if (wasMaximized) {
                    if (window.extendedState and Frame.MAXIMIZED_BOTH != Frame.MAXIMIZED_BOTH) {
                        window.extendedState = savedExtendedState
                    }
                } else {
                    if (window.extendedState and Frame.MAXIMIZED_BOTH != 0) {
                        window.extendedState = savedExtendedState and Frame.MAXIMIZED_BOTH.inv()
                    }
                    if (saved.placement == null) {
                        window.bounds = savedBounds
                    }
                }
            } else {
                // Окно скрыто (например, в трей): восстанавливаем стили без повторного показа.
                api.setWindowPos.invoke(
                    api.user32,
                    hwnd,
                    null,
                    0,
                    0,
                    0,
                    0,
                    SWP_NOMOVE or SWP_NOSIZE or SWP_NOZORDER or SWP_NOOWNERZORDER or SWP_NOACTIVATE or SWP_FRAMECHANGED
                )
                window.extendedState = savedExtendedState
                if (!wasMaximized) {
                    window.bounds = savedBounds
                }
            }

            window.revalidate()
            window.repaint()
        }
    }

    private fun isWinBoolTrue(api: Bindings, result: Any?): Boolean =
        result != null && (api.boolValue.invoke(result) as? Boolean == true)
}
