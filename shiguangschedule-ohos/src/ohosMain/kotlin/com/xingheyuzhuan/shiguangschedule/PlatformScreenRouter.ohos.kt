package com.xingheyuzhuan.shiguangschedule

import androidx.compose.runtime.Composable
import androidx.navigation3.runtime.EntryProviderScope

/** 只接受 OHOS 页面类型的注册辅助函数，传错平台类型将编译失败。 */
private inline fun <reified K : Destination.OhosDestination> EntryProviderScope<Destination>.ohosEntry(
    noinline content: @Composable (K) -> Unit
) = entry<K>(content = content)

actual fun EntryProviderScope<Destination>.platformEntryBuilder(
    onNavigate: (Destination) -> Unit,
    onBack: () -> Unit
) {
    // TODO: OHOS 专属页面在此通过 ohosEntry<...> { ... } 注册
    // 目前 Navigation.kt 尚未定义具体的 OhosDestination 页面，
    // 与 iOS 实现保持一致：先预留类型安全的注册入口。
}
