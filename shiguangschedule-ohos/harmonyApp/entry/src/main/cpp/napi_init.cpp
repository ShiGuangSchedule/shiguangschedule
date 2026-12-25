#include "napi/native_api.h"
#include "hilog/log.h"
#include <rawfile/raw_file_manager.h>
#include <dlfcn.h>

extern "C" void androidx_compose_ui_arkui_init(void* env, void* exports);
extern "C" void* MainArkUIViewController(void* env);
extern "C" void InitOhosRuntime(napi_env env, napi_value context);

// AKInterop 运行时注册入口（由 libkn.so 的 @CName 导出）
extern "C" void org_cpf_kotlin_akinterop_register(
    napi_env env, napi_value exports, const char* bundleName, const char* moduleName);

// 避免工程侧未定义 LOG_DOMAIN 时编译失败
#ifndef LOG_DOMAIN
#define LOG_DOMAIN 0x0000
#endif

static napi_value MainArkUIViewControllerWrapper(napi_env env, napi_callback_info info) {
    return reinterpret_cast<napi_value>(MainArkUIViewController(env));
}

static napi_value InitRuntimeWrapper(napi_env env, napi_callback_info info) {
    size_t argc = 1;
    napi_value args[1] = {nullptr};
    napi_get_cb_info(env, info, &argc, args, nullptr, nullptr);
    if (argc > 0 && args[0] != nullptr) {
        InitOhosRuntime(env, args[0]);
    }
    napi_value undefined = nullptr;
    napi_get_undefined(env, &undefined);
    return undefined;
}

EXTERN_C_START
static napi_value Init(napi_env env, napi_value exports) {
    androidx_compose_ui_arkui_init(env, exports);
    org_cpf_kotlin_akinterop_register(
        env, exports, "com.xingheyuzhuan.shiguangschedule", "entry");
    napi_property_descriptor desc[] = {
        {"initRuntime", nullptr, InitRuntimeWrapper, nullptr, nullptr, nullptr, napi_default, nullptr},
        {"MainArkUIViewController", nullptr, MainArkUIViewControllerWrapper, nullptr, nullptr, nullptr, napi_default, nullptr},
    };
    napi_define_properties(env, exports, sizeof(desc) / sizeof(desc[0]), desc);
    return exports;
}
EXTERN_C_END

static napi_module demoModule = {
    .nm_version = 1,
    .nm_flags = 0,
    .nm_filename = nullptr,
    .nm_register_func = Init,
    .nm_modname = "entry",
    .nm_priv = ((void*)0),
    .reserved = { 0 },
};

extern "C" __attribute__((constructor)) void RegisterEntryModule(void)
{
    napi_module_register(&demoModule);
}
