package com.xingheyuzhuan.shiguangschedule

import androidx.compose.ui.napi.JsEnv
import androidx.compose.ui.platform.Context
import androidx.compose.ui.res.internal.OhosAssetReader
import androidx.compose.ui.window.ComposeArkUIViewController
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.initMainHandler
import org.cpf.kotlin.akinterop.OhosFFIContext
import org.cpf.kotlin.akinterop.generated.registerKNExports
import org.koin.core.annotation.KoinApplication
import org.koin.plugin.module.dsl.startKoin
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_env
import platform.ArkTS.ArkTS_Napi_NativeModule.napi_value
import kotlin.concurrent.Volatile
import kotlin.experimental.ExperimentalNativeApi

@KoinApplication
class OhosKoinApp

/** Compose 容器控制器 ID。 */
private const val PRIMARY_CONTROLLER_ID = "Compose_0"

@Volatile
private var ohosRuntimeInitialized = false

/** OHOS 运行时初始化入口。 */
@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@CName("InitOhosRuntime")
fun initOhosRuntime(env: napi_env, context: napi_value) {
    if (ohosRuntimeInitialized) return
    ohosRuntimeInitialized = true

    try {
        initMainHandler(env)
        JsEnv.init(env)

        val contextRef = JsEnv.createReference(context)
        val composeContext = object : Context {
            override val rawValue: napi_value
                get() = JsEnv.getReferenceValue(contextRef)
                    ?: error("Ohos ability context reference is no longer valid")
        }
        OhosAssetReader.setContext(composeContext, PRIMARY_CONTROLLER_ID)

        startKoin<OhosKoinApp>()
    } catch (e: Throwable) {
        ohosRuntimeInitialized = false
        e.printStackTrace()
    }
}

/** Compose UI 入口。 */
@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@CName("MainArkUIViewController")
fun MainArkUIViewController(env: napi_env): napi_value {
    return ComposeArkUIViewController(
        env = env,
        configure = { id = PRIMARY_CONTROLLER_ID }
    ) {
        App()
    }
}

/** AKInterop 注册入口。 */
@OptIn(ExperimentalNativeApi::class, ExperimentalForeignApi::class)
@CName("org_cpf_kotlin_akinterop_register")
fun registerAkInterop(
    env: napi_env,
    exports: napi_value,
    bundleName: CPointer<ByteVar>,
    moduleName: CPointer<ByteVar>,
) {
    OhosFFIContext.init(env, exports, bundleName.toKString(), moduleName.toKString())
    registerKNExports(env, exports)
}
