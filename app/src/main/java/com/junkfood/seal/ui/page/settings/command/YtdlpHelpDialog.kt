package com.junkfood.seal.ui.page.settings.command

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R

@Composable
fun YtdlpHelpDialog(onDismissRequest: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(text = stringResource(R.string.ytdlp_args_help), fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    R.string.help_cmd_f,
                    R.string.help_cmd_x,
                    R.string.help_cmd_sub,
                    R.string.help_cmd_embed,
                    R.string.help_cmd_playlist,
                    R.string.help_cmd_output,
                    R.string.help_cmd_custom_dir,
                    R.string.help_cmd_sponsorblock,
                    R.string.help_cmd_cookies,
                    R.string.help_cmd_proxy,
                    R.string.help_cmd_limit_rate,
                ).forEach { resId ->
                    Text(text = stringResource(resId), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(android.R.string.ok))
            }
        }
    )
}
