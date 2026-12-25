package com.xingheyuzhuan.shiguangschedule.ui.settings.additional

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import org.koin.mp.KoinPlatform
import shiguangschedule.shared.generated.resources.Res
import shiguangschedule.shared.generated.resources.a11y_back
import shiguangschedule.shared.generated.resources.arrow_back_24px
import shiguangschedule.shared.generated.resources.text_open_source_licenses_load_failed
import shiguangschedule.shared.generated.resources.text_open_source_licenses_unsupported
import shiguangschedule.shared.generated.resources.title_open_source_licenses

/** 开源许可内容能力。 */
interface OpenSourceLicensesContentSupport {
    /** null 表示加载成功，非 null 为错误信息。 */
    suspend fun load(): String?

    @Composable
    fun Content(modifier: Modifier = Modifier)
}

@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    val contentSupport = KoinPlatform.getKoinOrNull()
        ?.getOrNull<OpenSourceLicensesContentSupport>()

    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(contentSupport) {
        if (contentSupport == null) return@LaunchedEffect
        errorMessage = contentSupport.load()
        loaded = errorMessage == null
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Top + WindowInsetsSides.Horizontal
        ),
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(Res.string.title_open_source_licenses))
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = vectorResource(Res.drawable.arrow_back_24px),
                            contentDescription = stringResource(Res.string.a11y_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.Center
        ) {
            when {
                contentSupport == null -> {
                    LicensesMessage(
                        text = stringResource(Res.string.text_open_source_licenses_unsupported)
                    )
                }

                errorMessage != null -> {
                    LicensesMessage(
                        text = stringResource(
                            Res.string.text_open_source_licenses_load_failed,
                            errorMessage.orEmpty()
                        )
                    )
                }

                loaded -> {
                    contentSupport.Content(
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun LicensesMessage(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(16.dp)
    )
}
