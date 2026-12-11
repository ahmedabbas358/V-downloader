package com.junkfood.seal.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.junkfood.seal.R
import com.junkfood.seal.billing.BillingErrorSanitizer
import com.junkfood.seal.billing.BillingNoticeEvent
import com.junkfood.seal.billing.ProProductId
import com.junkfood.seal.billing.RemoteControlPolicy
import com.junkfood.seal.ui.common.cinematicGlass
import com.tencent.mmkv.MMKV
import java.util.Locale

private const val KEY_DISMISSED_REMOTE_NOTICE_VERSION = "dismissed_remote_notice_version"

@Composable
fun ProFeatureGateDialog(
    featureTitle: String,
    featureDescription: String,
    showUpgradeAction: Boolean = true,
    onDismissRequest: () -> Unit,
    onOpenUpgrade: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = featureTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Text(
                text = featureDescription,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            if (showUpgradeAction) {
                Button(
                    onClick = {
                        onDismissRequest()
                        onOpenUpgrade()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WorkspacePremium,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pro_gate_cta_upgrade))
                }
            } else {
                Button(onClick = onDismissRequest) {
                    Text(stringResource(R.string.confirm))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(R.string.close))
            }
        },
    )
}

@Composable
fun BillingStatusNoticeDialog(
    notice: BillingNoticeEvent,
    supportDeviceId: String,
    onDismiss: () -> Unit,
    onCopySupportId: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val icon: ImageVector
    val iconTint: Color
    val title: String
    val message: String
    val showSupportId: Boolean

    when (notice) {
        is BillingNoticeEvent.PurchaseActivated -> {
            icon = Icons.Outlined.CheckCircle
            iconTint = MaterialTheme.colorScheme.primary
            title = stringResource(R.string.billing_notice_activated_title)
            val sourceLabel =
                when {
                    notice.viaVipGrant -> stringResource(R.string.pro_source_vip)
                    notice.productId == ProProductId.PRO_YEARLY -> stringResource(R.string.pro_plan_yearly)
                    notice.productId == ProProductId.PRO_MONTHLY -> stringResource(R.string.pro_plan_monthly)
                    notice.productId == ProProductId.PLUS_YEARLY -> stringResource(R.string.pro_plan_plus_yearly)
                    notice.productId == ProProductId.PLUS_MONTHLY -> stringResource(R.string.pro_plan_plus_monthly)
                    else -> stringResource(R.string.pro_title)
                }
            message = stringResource(R.string.billing_notice_activated_body, notice.tier.name, sourceLabel)
            showSupportId = false
        }
        BillingNoticeEvent.PurchasePending -> {
            icon = Icons.Outlined.HourglassTop
            iconTint = MaterialTheme.colorScheme.tertiary
            title = stringResource(R.string.billing_notice_pending_title)
            message = stringResource(R.string.billing_notice_pending_body)
            showSupportId = true
        }
        BillingNoticeEvent.PurchaseCanceled -> {
            icon = Icons.Outlined.Cancel
            iconTint = MaterialTheme.colorScheme.onSurfaceVariant
            title = stringResource(R.string.billing_notice_canceled_title)
            message = stringResource(R.string.billing_notice_canceled_body)
            showSupportId = false
        }
        is BillingNoticeEvent.PurchaseUnavailable -> {
            icon = Icons.Outlined.Info
            iconTint = MaterialTheme.colorScheme.secondary
            title = stringResource(R.string.billing_notice_unavailable_title)
            message =
                BillingErrorSanitizer.sanitizeUserMessage(
                    notice.reason,
                    stringResource(R.string.pro_checkout_unavailable_toast),
                )
            showSupportId = false
        }
        is BillingNoticeEvent.PurchaseFailed -> {
            icon = Icons.Outlined.ErrorOutline
            iconTint = MaterialTheme.colorScheme.error
            title = stringResource(R.string.billing_notice_failed_title)
            message =
                BillingErrorSanitizer.sanitizeUserMessage(
                    notice.reason,
                    stringResource(R.string.pro_verification_failed_safe),
                )
            showSupportId = true
        }
        is BillingNoticeEvent.EntitlementRevoked -> {
            icon = Icons.Outlined.ErrorOutline
            iconTint = MaterialTheme.colorScheme.error
            title = stringResource(R.string.billing_notice_revoked_title)
            message =
                BillingErrorSanitizer.sanitizeUserMessage(
                    notice.reason,
                    stringResource(R.string.pro_subscription_inactive_safe),
                )
            showSupportId = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(30.dp),
            )
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showSupportId && supportDeviceId.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.support_device_id),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = supportDeviceId,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(onClick = onCopySupportId, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = stringResource(R.string.billing_notice_copy_support),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (notice is BillingNoticeEvent.PurchaseFailed && onRetry != null) {
                Button(
                    onClick = {
                        onDismiss()
                        onRetry()
                    }
                ) {
                    Text(stringResource(R.string.billing_notice_retry))
                }
            } else {
                Button(onClick = onDismiss) {
                    Text(stringResource(R.string.confirm))
                }
            }
        },
        dismissButton =
            if (notice is BillingNoticeEvent.PurchaseFailed && onRetry != null) {
                {
                    OutlinedButton(onClick = onDismiss) {
                        Text(stringResource(R.string.close))
                    }
                }
            } else {
                null
            },
    )
}

@Composable
fun RemoteAdminNoticeBanner(
    policy: RemoteControlPolicy,
    modifier: Modifier = Modifier,
) {
    val isArabic = Locale.getDefault().language.equals("ar", ignoreCase = true)
    val noticeText =
        remember(policy.noticeMessageAr, policy.noticeMessageEn, isArabic) {
            if (isArabic) {
                policy.noticeMessageAr.ifBlank { policy.noticeMessageEn }
            } else {
                policy.noticeMessageEn.ifBlank { policy.noticeMessageAr }
            }.trim()
        }
    var dismissedVersion by remember {
        mutableLongStateOf(MMKV.defaultMMKV().decodeLong(KEY_DISMISSED_REMOTE_NOTICE_VERSION, 0L))
    }
    val visible = noticeText.isNotEmpty() && policy.policyVersion > dismissedVersion

    AnimatedVisibility(visible = visible) {
        Surface(
            modifier =
                modifier
                    .fillMaxWidth()
                    .cinematicGlass(cornerRadius = 16.dp, accentGlowAlpha = 0.14f),
            shape = RoundedCornerShape(16.dp),
            color = Color.Transparent,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Campaign,
                    contentDescription = stringResource(R.string.remote_notice_label),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.remote_notice_label),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = noticeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                IconButton(
                    onClick = {
                        MMKV.defaultMMKV().encode(KEY_DISMISSED_REMOTE_NOTICE_VERSION, policy.policyVersion)
                        dismissedVersion = policy.policyVersion
                    },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.remote_notice_dismiss),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
