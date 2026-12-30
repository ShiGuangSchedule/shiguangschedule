package com.xingheyuzhuan.shiguangschedule

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.xingheyuzhuan.shiguangschedule.component.DesktopToastHost
import com.xingheyuzhuan.shiguangschedule.component.DesktopTray
import com.xingheyuzhuan.shiguangschedule.component.rememberDesktopFileDropState
import com.xingheyuzhuan.shiguangschedule.data.di.AppStorage
import com.xingheyuzhuan.shiguangschedule.data.di.TargetPlatform
import com.xingheyuzhuan.shiguangschedule.data.di.isPlatformSupported
import com.xingheyuzhuan.shiguangschedule.service.DesktopAppController
import com.xingheyuzhuan.shiguangschedule.ui.components.BrowserExtensionDetailsDialog
import com.xingheyuzhuan.shiguangschedule.ui.settings.SettingsViewModel
import com.xingheyuzhuan.shiguangschedule.ui.settings.additional.PlatformLocaleManager
import com.xingheyuzhuan.shiguangschedule.ui.theme.LocalIsDarkTheme
import com.xingheyuzhuan.shiguangschedule.ui.theme.ShiguangScheduleTheme
import com.xingheyuzhuan.shiguangschedule.ui.theme.rememberSystemDark
import dev.nucleusframework.application.DecoratedWindow
import dev.nucleusframework.application.NucleusBackend
import dev.nucleusframework.application.aotTraining
import dev.nucleusframework.application.nucleusApplication
import dev.nucleusframework.autolaunch.AutoLaunch
import dev.nucleusframework.window.DecoratedWindowDefaults
import dev.nucleusframework.window.LocalWindowChromeInsets
import dev.nucleusframework.window.TitleBarPlacement
import dev.nucleusframework.window.WindowAppearance
import dev.nucleusframework.window.WindowAppearanceMode
import dev.nucleusframework.window.WindowBackground
import dev.nucleusframework.window.WindowControls
import dev.nucleusframework.window.WindowScaffold
import dev.nucleusframework.window.styling.LocalTitleBarStyle
import dev.nucleusframework.window.windowDragArea
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Configuration
import org.koin.core.annotation.KoinApplication
import org.koin.core.annotation.Module
import org.koin.core.context.GlobalContext
import org.koin.plugin.module.dsl.startKoin
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_browser_extension
import shiguangschedule.shared.generated.resources.app_name
import shiguangschedule.shared.generated.resources.build_24px
import shiguangschedule.shared.generated.resources.extension_24px
import shiguangschedule.shared.generated.resources.ic_launcher_foreground
import shiguangschedule.shared.generated.resources.ic_launcher_foreground_dark
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.io.PrintWriter
import java.io.StringWriter
import java.util.logging.FileHandler
import java.util.logging.Level
import java.util.logging.Logger
import java.util.logging.SimpleFormatter
import kotlin.time.Duration.Companion.milliseconds

@Module
@Configuration
@ComponentScan("com.xingheyuzhuan.shiguangschedule")
@Suppress("unused")
class DesktopAppConfig

@KoinApplication
class DesktopKoinApp

fun main(args: Array<String>) {
    val rootLogger = Logger.getLogger("")

    try {
        startKoin<DesktopKoinApp>()
    } catch (e: Throwable) {
        e.printStackTrace()
    }

    setupLogging()
    rootLogger.info("应用启动，日志系统已就绪")

    PlatformLocaleManager.initialize()

    val startedAtLogin = AutoLaunch.wasStartedAtLogin(args)

    nucleusApplication(backend = NucleusBackend.Tao) {
        aotTraining()
        val isMacOS = isPlatformSupported(TargetPlatform.MACOS)
        var fatalError by remember { mutableStateOf<String?>(null) }
        var showMainWindow by remember { mutableStateOf(!startedAtLogin) }
        var pendingHideWindow by remember { mutableStateOf(false) }
        var showWindowRequestId by remember { mutableStateOf(0) }
        var showBrowserExtensionDialog by remember { mutableStateOf(false) }

        val desktopAppStorage = GlobalContext.get().get<AppStorage>()
        val windowStateFile = windowStateFile(desktopAppStorage)
        val savedWindowState = SavedWindowState.fromFile(windowStateFile)
        var pendingInitialPlacement by remember {
            mutableStateOf(
                savedWindowState?.placement?.takeIf {
                    it == WindowPlacement.Maximized || it == WindowPlacement.Fullscreen
                }
            )
        }
        val mainWindowState = rememberWindowState(
            width = savedWindowState?.width?.dp ?: 1000.dp,
            height = savedWindowState?.height?.dp ?: 700.dp,
            position = savedWindowState?.position ?: WindowPosition.Aligned(Alignment.Center),
            placement = WindowPlacement.Floating
        )

        var lastFloating by remember {
            mutableStateOf(
                savedWindowState?.copy(placement = WindowPlacement.Floating)
                    ?: SavedWindowState(1000f, 700f, 0f, 0f, WindowPlacement.Floating)
            )
        }
        LaunchedEffect(
            mainWindowState.size,
            mainWindowState.position,
            mainWindowState.placement,
            mainWindowState.isMinimized,
            showMainWindow,
            pendingHideWindow
        ) {
            if (!showMainWindow || mainWindowState.isMinimized || pendingHideWindow) return@LaunchedEffect

            val placement = mainWindowState.placement
            if (placement == WindowPlacement.Floating) {
                val pos = mainWindowState.position
                if (pos is WindowPosition.Absolute) {
                    lastFloating = SavedWindowState(
                        width = mainWindowState.size.width.value,
                        height = mainWindowState.size.height.value,
                        x = pos.x.value,
                        y = pos.y.value,
                        placement = WindowPlacement.Floating
                    )
                }
            }
            val toSave = if (placement == WindowPlacement.Floating) {
                lastFloating
            } else {
                lastFloating.copy(placement = placement)
            }
            toSave.saveTo(windowStateFile)
        }

        LaunchedEffect(showMainWindow) {
            val target = pendingInitialPlacement ?: return@LaunchedEffect
            if (!showMainWindow) return@LaunchedEffect
            pendingInitialPlacement = null
            delay(100.milliseconds)
            if (showMainWindow && !pendingHideWindow) {
                mainWindowState.placement = target
            }
        }

        fun requestHideMainWindow() {
            if (isMacOS) {
                pendingHideWindow = true
            } else {
                showMainWindow = false
                mainWindowState.isMinimized = true
            }
        }

        LaunchedEffect(Unit) {
            if (showMainWindow && isMacOS) {
                var attempts = 0
                while (attempts < 10) {
                    if (AutoLaunch.wasStartedAtLogin(args)) {
                        requestHideMainWindow()
                        break
                    }
                    attempts++
                    delay(100.milliseconds)
                }
            }
        }

        val appController = GlobalContext.get().get<DesktopAppController>()

        LaunchedEffect(Unit) {
            appController.showWindowEvent.collect {
                pendingHideWindow = false
                showMainWindow = true
                mainWindowState.isMinimized = false
                showWindowRequestId++
            }
        }

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val errorText = getStackTraceText("UI 线程崩溃 [${thread.name}]", throwable)
            rootLogger.severe(errorText)
            fatalError = errorText
        }

        val fileDropState = rememberDesktopFileDropState()

        DesktopTray()

        DecoratedWindow(
            visible = showMainWindow,
            onCloseRequest = {
                requestHideMainWindow()
            },
            state = mainWindowState,
            title = stringResource(Res.string.app_name),
            icon = painterResource(
                if (rememberSystemDark()) Res.drawable.ic_launcher_foreground_dark
                else Res.drawable.ic_launcher_foreground
            )
        ) {
            var needsPostFullscreenHideGuard by remember { mutableStateOf(false) }

            LaunchedEffect(pendingHideWindow) {
                if (!pendingHideWindow) return@LaunchedEffect
                if (isMacOS) {
                    val isInFullscreen =
                        mainWindowState.placement == WindowPlacement.Fullscreen || nucleusWindow.isFullscreen
                    if (isInFullscreen) {
                        if (mainWindowState.placement == WindowPlacement.Fullscreen) {
                            mainWindowState.placement = WindowPlacement.Floating
                        } else if (nucleusWindow.isFullscreen) {
                            nucleusWindow.setFullscreen(false)
                        }
                        withTimeoutOrNull(2500.milliseconds) {
                            while (nucleusWindow.isFullscreen) {
                                delay(50.milliseconds)
                            }
                        }
                        // macOS 退出原生全屏时 styleMask 会先于 Space 退场动画变化，
                        // 等待动画完全结束后再隐藏窗口，避免残留空全屏桌面或被系统重新拉起
                        delay(800.milliseconds)
                        needsPostFullscreenHideGuard = true
                    }
                    if (!pendingHideWindow) return@LaunchedEffect
                    showMainWindow = false
                    pendingHideWindow = false
                } else {
                    showMainWindow = false
                    mainWindowState.isMinimized = true
                    pendingHideWindow = false
                }
            }

            LaunchedEffect(showMainWindow, showWindowRequestId) {
                if (showMainWindow) {
                    needsPostFullscreenHideGuard = false
                    delay(100.milliseconds)
                    nucleusWindow.toFront()
                    nucleusWindow.requestFocus()
                } else if (isMacOS && needsPostFullscreenHideGuard) {
                    delay(400.milliseconds)
                    needsPostFullscreenHideGuard = false
                    nucleusWindow.hide()
                }
            }

            DesktopWindowThemeWrapper {
                val isDark = LocalIsDarkTheme.current

                WindowAppearance(
                    if (isDark) WindowAppearanceMode.Dark else WindowAppearanceMode.Light
                )

                WindowBackground(Color.Transparent)

                WindowScaffold(
                    titleBarPlacement = TitleBarPlacement.Overlay(),
                    titleBar = {
                        val insets = LocalWindowChromeInsets.current

                        val viewModel: SettingsViewModel = koinViewModel()
                        val state by viewModel.uiState.collectAsState()
                        val isDevMode = state.appSettings.developerModeEnabled

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .windowDragArea(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(insets.controlsInsets)
                                    .padding(start = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.size(24.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            painter = painterResource(
                                                if (LocalIsDarkTheme.current) {
                                                    Res.drawable.ic_launcher_foreground_dark
                                                } else {
                                                    Res.drawable.ic_launcher_foreground
                                                }
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                    if (isDevMode) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 3.dp, y = (-3).dp)
                                                .size(14.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = vectorResource(Res.drawable.build_24px),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(10.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(Res.string.app_name),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }

                            Row(
                                modifier = Modifier.align(Alignment.CenterEnd),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { showBrowserExtensionDialog = true }
                                ) {
                                    Icon(
                                        imageVector = vectorResource(Res.drawable.extension_24px),
                                        contentDescription = stringResource(Res.string.a11y_browser_extension),
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                if (!isPlatformSupported(TargetPlatform.MACOS)) {
                                    val baseStyle = if (isDark) {
                                        DecoratedWindowDefaults.darkTitleBarStyle()
                                    } else {
                                        DecoratedWindowDefaults.lightTitleBarStyle()
                                    }
                                    val windowControlsStyle = baseStyle.copy(
                                        colors = baseStyle.colors.copy(
                                            controlButtonIconColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    )
                                    CompositionLocalProvider(LocalTitleBarStyle provides windowControlsStyle) {
                                        WindowControls()
                                    }
                                }
                            }
                        }
                    },
                ) { contentPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .dragAndDropTarget(
                                shouldStartDragAndDrop = { true },
                                target = fileDropState.target
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(contentPadding)
                        ) {
                            if (fatalError != null) {
                                SelectionContainer(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(16.dp)
                                ) {
                                    Text(
                                        text = "应用运行遇到严重错误:\n\n$fatalError",
                                        modifier = Modifier.verticalScroll(rememberScrollState())
                                    )
                                }
                            } else {
                                App()
                            }
                        }
                    }

                    if (showBrowserExtensionDialog) {
                        BrowserExtensionDetailsDialog(
                            onDismissRequest = { showBrowserExtensionDialog = false }
                        )
                    }

                    Popup(
                        alignment = Alignment.BottomEnd,
                        offset = IntOffset(-24, -24),
                        properties = PopupProperties(
                            focusable = false,
                            dismissOnBackPress = false,
                            dismissOnClickOutside = false,
                            clippingEnabled = false
                        )
                    ) {
                        DesktopToastHost()
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopWindowThemeWrapper(content: @Composable () -> Unit) {
    val viewModel: SettingsViewModel = koinViewModel()
    val state by viewModel.uiState.collectAsState()

    val langVersion by PlatformLocaleManager.languageVersion.collectAsState()

    if (state.isReady) {
        ShiguangScheduleTheme(settings = state.appSettings) {
            key(langVersion) {
                content()
            }
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
            key(langVersion) {
                content()
            }
        }
    }
}

private data class SavedWindowState(
    val width: Float,
    val height: Float,
    val x: Float,
    val y: Float,
    val placement: WindowPlacement = WindowPlacement.Floating
) {
    val position: WindowPosition
        get() = WindowPosition.Absolute(x.dp, y.dp)

    companion object {
        fun fromFile(file: File): SavedWindowState? = try {
            if (file.exists()) {
                val parts = file.readText().trim().split(",")
                if (parts.size == 5 && parts[0].toFloat() > 0 && parts[1].toFloat() > 0) {
                    val x = parts[2].toFloat()
                    val y = parts[3].toFloat()
                    if (x < 0f || y < 0f || x > 32767f || y > 32767f) {
                        null
                    } else {
                        SavedWindowState(
                            width = parts[0].toFloat(),
                            height = parts[1].toFloat(),
                            x = x,
                            y = y,
                            placement = runCatching { WindowPlacement.valueOf(parts[4]) }
                                .getOrDefault(WindowPlacement.Floating)
                        )
                    }
                } else null
            } else null
        } catch (e: Exception) {
            null
        }
    }

    fun saveTo(file: File) {
        try {
            file.writeText("$width,$height,$x,$y,${placement.name}")
        } catch (e: Exception) {
            // ignore
        }
    }
}

private fun windowStateFile(appStorage: AppStorage): File =
    File(appStorage.cacheDir.toString(), "window-state.txt")

private fun setupLogging() {
    try {
        val appStorage = GlobalContext.get().get<AppStorage>()
        val logDir = File(appStorage.cacheDir.toString()).apply { mkdirs() }
        val logFile = File(logDir, "shiguangschedule-runtime.log").absolutePath

        val fileHandler = FileHandler(logFile, 5 * 1024 * 1024, 10, true).apply {
            formatter = SimpleFormatter()
            level = Level.INFO
            encoding = "UTF-8"
        }

        val rootLogger = Logger.getLogger("")
        rootLogger.addHandler(fileHandler)
        rootLogger.level = Level.INFO

        System.setOut(PrintStream(LoggerOutputStream(rootLogger, Level.INFO), true, "UTF-8"))
        System.setErr(PrintStream(LoggerOutputStream(rootLogger, Level.SEVERE), true, "UTF-8"))

    } catch (e: Exception) {
        e.printStackTrace()
    }
}

private class LoggerOutputStream(
    private val logger: Logger,
    private val level: Level
) : ByteArrayOutputStream() {

    // 单字节写入：检测换行，遇到换行就 flush
    override fun write(b: Int) {
        super.write(b)
        if (b == '\n'.code) flush()
    }

    // 批量写入：逐字节走 write(Int)，这样才能检测换行
    override fun write(b: ByteArray, off: Int, len: Int) {
        for (i in off until off + len) {
            write(b[i].toInt() and 0xFF)
        }
    }

    override fun flush() {
        if (size() > 0) {
            val msg = toString("UTF-8").trimEnd()
            if (msg.isNotEmpty()) {
                logger.log(level, msg)
            }
            reset()
        }
    }
}
private fun getStackTraceText(prefix: String, throwable: Throwable): String {
    val sw = StringWriter()
    throwable.printStackTrace(PrintWriter(sw))
    return "[$prefix]\n${sw}"
}
