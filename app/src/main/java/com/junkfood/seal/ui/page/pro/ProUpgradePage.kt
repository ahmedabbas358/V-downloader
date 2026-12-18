package com.junkfood.seal.ui.page.pro

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentCut
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.HourglassTop
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Payment
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.junkfood.seal.R
import com.junkfood.seal.billing.BillingChannel
import com.junkfood.seal.billing.BillingErrorSanitizer
import com.junkfood.seal.billing.BillingProduct
import com.junkfood.seal.billing.ClientTransferOrderStatus
import com.junkfood.seal.billing.DirectCheckoutOutcome
import com.junkfood.seal.billing.DirectTransferMethodInfo
import com.junkfood.seal.billing.EntitlementRepository
import com.junkfood.seal.billing.EntitlementSource
import com.junkfood.seal.billing.EntitlementState
import com.junkfood.seal.billing.PlanTier
import com.junkfood.seal.billing.ProProductId
import com.junkfood.seal.billing.PurchaseOutcome
import com.junkfood.seal.billing.TierLimits
import com.junkfood.seal.ui.common.cinematicGlass
import com.junkfood.seal.ui.common.cinematicGlassChip
import com.junkfood.seal.ui.component.BackButton
import com.junkfood.seal.ui.theme.CinematicAmbientBackdrop
import com.junkfood.seal.util.ToastUtil
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private data class ProBenefitItem(
    val icon: ImageVector,
    val titleRes: Int,
    val descRes: Int,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProUpgradePage(
    onNavigateBack: () -> Unit,
    entitlementRepository: EntitlementRepository = koinInject(),
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val entitlementState by entitlementRepository.entitlementStateFlow.collectAsStateWithLifecycle()
    val remotePolicy by entitlementRepository.remotePolicyFlow.collectAsStateWithLifecycle()
    val quotaSnapshot by entitlementRepository.quotaSnapshotFlow.collectAsStateWithLifecycle()
    val currentTier by entitlementRepository.currentTierFlow.collectAsStateWithLifecycle()
    val rawProducts by entitlementRepository.productsFlow.collectAsStateWithLifecycle()
    val directMethods by entitlementRepository.directPaymentMethodsFlow.collectAsStateWithLifecycle()
    val directOrders by entitlementRepository.directOrdersFlow.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { entitlementRepository.refreshQuotaSnapshot() }

    // Automatically sync subscription state with server whenever user returns from checkout browser / Play Store
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { entitlementRepository.syncRemoteControl() }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val effectiveProducts =
        remember(rawProducts, remotePolicy.pricingDisplay) {
            val pricing = remotePolicy.pricingDisplay
            val byId = rawProducts.associateBy { it.productId }.toMutableMap()
            fun fallbackProduct(
                id: String,
                price: String,
                period: String,
                trial: Boolean,
                best: Boolean,
                tier: PlanTier,
            ) =
                BillingProduct(
                    productId = id,
                    isSubscription = true,
                    formattedPrice = price,
                    billingPeriodLabel = period,
                    hasFreeTrial = trial && pricing.trialDays > 0,
                    trialLabel = if (pricing.trialDays > 0) "${pricing.trialDays}d" else "",
                    isBestValue = best,
                    isStoreBacked = false,
                    tier = tier,
                )

            listOf(
                byId[ProProductId.PRO_YEARLY]?.let {
                    if (it.isStoreBacked) it
                    else it.copy(formattedPrice = pricing.proYearlyUsd.ifBlank { it.formattedPrice }, hasFreeTrial = pricing.trialDays > 0)
                } ?: fallbackProduct(ProProductId.PRO_YEARLY, pricing.proYearlyUsd, "/yr", trial = true, best = true, tier = PlanTier.PRO),
                byId[ProProductId.PLUS_YEARLY]?.let {
                    if (it.isStoreBacked) it
                    else it.copy(formattedPrice = pricing.plusYearlyUsd.ifBlank { it.formattedPrice })
                } ?: fallbackProduct(ProProductId.PLUS_YEARLY, pricing.plusYearlyUsd, "/yr", trial = false, best = false, tier = PlanTier.PLUS),
                byId[ProProductId.PRO_MONTHLY]?.let {
                    if (it.isStoreBacked) it
                    else it.copy(formattedPrice = pricing.proMonthlyUsd.ifBlank { it.formattedPrice })
                } ?: fallbackProduct(ProProductId.PRO_MONTHLY, pricing.proMonthlyUsd, "/mo", trial = false, best = false, tier = PlanTier.PRO),
                byId[ProProductId.PLUS_MONTHLY]?.let {
                    if (it.isStoreBacked) it
                    else it.copy(formattedPrice = pricing.plusMonthlyUsd.ifBlank { it.formattedPrice })
                } ?: fallbackProduct(ProProductId.PLUS_MONTHLY, pricing.plusMonthlyUsd, "/mo", trial = false, best = false, tier = PlanTier.PLUS),
            )
        }

    var isAnnualCycle by remember { mutableStateOf(true) }
    val cycleFilteredProducts =
        remember(effectiveProducts, isAnnualCycle) {
            effectiveProducts.filter { p ->
                val isYearly =
                    p.productId == ProProductId.PRO_YEARLY || p.productId == ProProductId.PLUS_YEARLY
                if (isAnnualCycle) isYearly else !isYearly
            }
        }

    var selectedProductId by remember { mutableStateOf(ProProductId.PRO_YEARLY) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var licenseInput by remember { mutableStateOf("") }
    var showManualDialog by remember { mutableStateOf(false) }
    var activeTransferOrder by remember { mutableStateOf<DirectCheckoutOutcome.TransferOrderCreated?>(null) }
    var selectedRailId by remember { mutableStateOf("") }
    var payerName by remember { mutableStateOf("") }
    var payerContact by remember { mutableStateOf("") }
    var transferMethod by remember { mutableStateOf("") }
    var transferRef by remember { mutableStateOf("") }
    var isBusy by remember { mutableStateOf(false) }
    var isSyncing by remember { mutableStateOf(false) }

    val selectedProduct =
        cycleFilteredProducts.firstOrNull { it.productId == selectedProductId }
            ?: cycleFilteredProducts.firstOrNull()
    val isPro = entitlementState is EntitlementState.Pro
    val isPlayChannel = entitlementRepository.channel == BillingChannel.PLAY
    val isPlayCheckoutClosed = isPlayChannel && !remotePolicy.googlePlayBillingEnabled
    val isDirectCheckoutOpen = !isPlayChannel && remotePolicy.directPaymentsEnabled
    val displayLimits: TierLimits = remotePolicy.tierLimits.limitsForTier(currentTier)

    val benefits = remember {
        listOf(
            ProBenefitItem(Icons.Outlined.HighQuality, R.string.pro_feat_4k_title, R.string.pro_feat_4k_desc),
            ProBenefitItem(Icons.Outlined.Sync, R.string.pro_feat_sync_title, R.string.pro_feat_sync_desc),
            ProBenefitItem(Icons.Outlined.Subtitles, R.string.pro_feat_subs_title, R.string.pro_feat_subs_desc),
            ProBenefitItem(Icons.Outlined.AutoAwesome, R.string.pro_feat_cinema_title, R.string.pro_feat_cinema_desc),
            ProBenefitItem(Icons.Outlined.ContentCut, R.string.pro_feat_tools_title, R.string.pro_feat_tools_desc),
        )
    }

    fun findActivity(): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.pro_title), fontWeight = FontWeight.Bold) },
                navigationIcon = { BackButton(onNavigateBack) },
                actions = {
                    val statusTextRes =
                        when {
                            entitlementState is EntitlementState.VerificationPending ->
                                R.string.pro_status_pending
                            currentTier == PlanTier.PRO -> R.string.pro_status_active
                            currentTier == PlanTier.PLUS -> R.string.pro_status_plus_active
                            else -> R.string.pro_status_free
                        }
                    Row(
                        modifier =
                            Modifier.padding(end = 12.dp)
                                .cinematicGlassChip(cornerRadius = 50.dp, selected = isPro)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (isPro) Icons.Outlined.CheckCircle else Icons.Rounded.WorkspacePremium,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint =
                                if (isPro) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(statusTextRes),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color =
                                if (isPro) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding =
                    PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = innerPadding.calculateTopPadding() + 8.dp,
                        bottom = innerPadding.calculateBottomPadding() + 32.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero Glass Card
                item {
                    Column(
                        modifier =
                            Modifier.fillMaxWidth()
                                .cinematicGlass(cornerRadius = 24.dp, accentGlowAlpha = 0.16f)
                                .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier =
                                Modifier.size(62.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.pro_hero_title),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.pro_hero_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Active Subscription / Verification Management Card
                if (entitlementState !is EntitlementState.Free) {
                    item {
                        SubscriptionManagementCard(
                            state = entitlementState,
                            isPlayChannel = isPlayChannel,
                            isSyncing = isSyncing,
                            onSyncClick = {
                                if (isSyncing) return@SubscriptionManagementCard
                                isSyncing = true
                                scope.launch {
                                    entitlementRepository.syncRemoteControl()
                                    isSyncing = false
                                    ToastUtil.makeToast(R.string.pro_synced_toast)
                                }
                            },
                            onManagePlayClick = {
                                val pkg = context.packageName
                                runCatching {
                                    uriHandler.openUri(
                                        "https://play.google.com/store/account/subscriptions?package=$pkg"
                                    )
                                }
                            },
                        )
                    }
                }

                // Live Tier Limits & Daily Usage Card
                item {
                    Column(
                        modifier =
                            Modifier.fillMaxWidth()
                                .cinematicGlass(cornerRadius = 20.dp, accentGlowAlpha = 0.08f)
                                .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.pro_daily_usage_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text =
                                    when (currentTier) {
                                        PlanTier.PRO -> "4K Ultra HD · ${displayLimits.maxConcurrentDownloads}x"
                                        PlanTier.PLUS -> "1080p Full HD · ${displayLimits.maxConcurrentDownloads}x"
                                        PlanTier.FREE -> "720p Max · ${displayLimits.maxConcurrentDownloads}x"
                                    },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        QuotaProgressRow(
                            label = stringResource(R.string.pro_quota_downloads),
                            used = quotaSnapshot.downloadsUsed,
                            limit = displayLimits.dailyDownloadsLimit,
                        )
                        QuotaProgressRow(
                            label = stringResource(R.string.pro_quota_subtitles),
                            used = quotaSnapshot.subtitlesUsed,
                            limit = displayLimits.dailySubtitlesLimit,
                        )
                        QuotaProgressRow(
                            label = stringResource(R.string.pro_quota_playlists),
                            used = quotaSnapshot.playlistItemsUsed,
                            limit = displayLimits.dailyPlaylistItemsLimit,
                        )
                        QuotaProgressRow(
                            label = stringResource(R.string.pro_quota_trims),
                            used = quotaSnapshot.trimsUsed,
                            limit = displayLimits.dailyTrimsLimit,
                        )
                    }
                }

                // Billing Cycle Switcher & Server-Synced Plan Selector (NO Lifetime)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(true to R.string.pro_cycle_annual, false to R.string.pro_cycle_monthly)
                                    .forEach { (annualOption, labelRes) ->
                                        val active = isAnnualCycle == annualOption
                                        Surface(
                                            onClick = {
                                                isAnnualCycle = annualOption
                                                val wantPro =
                                                    selectedProductId == ProProductId.PRO_YEARLY ||
                                                        selectedProductId == ProProductId.PRO_MONTHLY
                                                selectedProductId =
                                                    when {
                                                        annualOption && wantPro -> ProProductId.PRO_YEARLY
                                                        annualOption && !wantPro -> ProProductId.PLUS_YEARLY
                                                        !annualOption && wantPro -> ProProductId.PRO_MONTHLY
                                                        else -> ProProductId.PLUS_MONTHLY
                                                    }
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(11.dp),
                                            color =
                                                if (active) MaterialTheme.colorScheme.primaryContainer
                                                else Color.Transparent,
                                        ) {
                                            Text(
                                                text = stringResource(labelRes),
                                                style =
                                                    MaterialTheme.typography.labelMedium.copy(
                                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                                    ),
                                                color =
                                                    if (active) MaterialTheme.colorScheme.onPrimaryContainer
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
                                            )
                                        }
                                    }
                            }
                        }

                        cycleFilteredProducts.forEach { product ->
                            val isCurrentActivePlan =
                                (entitlementState as? EntitlementState.Pro)?.productId == product.productId
                            PlanOptionCard(
                                product = product,
                                selected = selectedProduct?.productId == product.productId,
                                isCurrentPlan = isCurrentActivePlan,
                                onClick = { selectedProductId = product.productId },
                            )
                        }
                    }
                }

                // Primary CTA + Restore + Direct License Key (non-Play only)
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val ctaLabel =
                            if (selectedProduct != null) {
                                stringResource(
                                    R.string.pro_cta_upgrade,
                                    "${selectedProduct.formattedPrice}${selectedProduct.billingPeriodLabel}",
                                )
                            } else {
                                stringResource(R.string.pro_title)
                            }
                        if (isPlayCheckoutClosed) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                            ) {
                                Text(
                                    text = stringResource(R.string.pro_billing_paused_notice),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                        Button(
                            onClick = {
                                if (isBusy || isPlayCheckoutClosed) return@Button
                                val targetId = selectedProduct?.productId ?: ProProductId.PRO_YEARLY
                                if (!isPlayChannel) {
                                    if (isDirectCheckoutOpen && directMethods?.manualEnabled == true) {
                                        val firstRail = directMethods?.transferMethods?.firstOrNull { it.enabled }
                                        if (selectedRailId.isBlank() && firstRail != null) {
                                            selectedRailId = firstRail.id
                                            transferMethod = firstRail.nameEn.ifBlank { firstRail.nameAr }
                                        } else if (transferMethod.isBlank()) {
                                            transferMethod =
                                                directMethods?.manualMethodsLabel?.takeIf { it.isNotBlank() }
                                                    ?: "Direct Transfer"
                                        }
                                        showManualDialog = true
                                    } else {
                                        showLicenseDialog = true
                                    }
                                    return@Button
                                }
                                val activity = findActivity() ?: return@Button
                                isBusy = true
                                scope.launch {
                                    entitlementRepository.launchPurchase(activity, targetId)
                                    isBusy = false
                                }
                            },
                            enabled = !isBusy && !isPlayCheckoutClosed,
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Icon(
                                imageVector =
                                    if (!isPlayChannel && isDirectCheckoutOpen && directMethods?.manualEnabled == true)
                                        Icons.Outlined.Payment
                                    else Icons.Rounded.WorkspacePremium,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text =
                                    if (!isPlayChannel && isDirectCheckoutOpen && directMethods?.manualEnabled == true)
                                        stringResource(R.string.pro_pay_local_transfer)
                                    else ctaLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }

                        if (!isPlayChannel && isDirectCheckoutOpen && directMethods?.manualEnabled == true) {
                            Text(
                                text = stringResource(R.string.pro_direct_no_cards_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (isBusy) return@OutlinedButton
                                    isBusy = true
                                    scope.launch {
                                        val restored = entitlementRepository.restorePurchases()
                                        isBusy = false
                                        ToastUtil.makeToast(
                                            context.getString(
                                                if (restored) R.string.pro_restore_success
                                                else R.string.pro_restore_none
                                            )
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Outlined.Restore, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.pro_restore_purchases), maxLines = 1)
                            }

                            if (!isPlayChannel) {
                                OutlinedButton(
                                    onClick = { showLicenseDialog = true },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Outlined.Key, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(R.string.pro_activate_license), maxLines = 1)
                                }
                            }
                        }
                    }
                }

                // Direct Transfer Orders Tracker (non-Play ONLY)
                if (!isPlayChannel && isDirectCheckoutOpen && directOrders.isNotEmpty()) {
                    item {
                        DirectOrdersHistoryCard(
                            orders = directOrders,
                            isSyncing = isSyncing,
                            onRefresh = {
                                if (isSyncing) return@DirectOrdersHistoryCard
                                isSyncing = true
                                scope.launch {
                                    entitlementRepository.refreshDirectOrders()
                                    entitlementRepository.syncRemoteControl()
                                    isSyncing = false
                                }
                            },
                        )
                    }
                }

                // Pro Benefits Glass Matrix
                item {
                    Column(
                        modifier =
                            Modifier.fillMaxWidth()
                                .cinematicGlass(cornerRadius = 22.dp, accentGlowAlpha = 0.08f)
                                .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        benefits.forEach { item ->
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(item.titleRes),
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = stringResource(item.descRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                // Hardware Security & Support Device ID Footer
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.pro_security_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        Surface(
                            modifier =
                                Modifier.clip(RoundedCornerShape(50))
                                    .clickable {
                                        clipboardManager.setText(
                                            AnnotatedString(entitlementRepository.supportDeviceId)
                                        )
                                        ToastUtil.makeToast(R.string.support_device_id_copied)
                                    },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                        ) {
                            Text(
                                text = "${stringResource(R.string.support_device_id)}: ${entitlementRepository.supportDeviceId}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

    if (showLicenseDialog && !isPlayChannel) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            icon = { Icon(Icons.Outlined.Key, null) },
            title = { Text(stringResource(R.string.pro_activate_license)) },
            text = {
                OutlinedTextField(
                    value = licenseInput,
                    onValueChange = { licenseInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.pro_license_key_hint)) },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                )
            },
            confirmButton = {
                Button(
                    enabled = licenseInput.isNotBlank() && !isBusy,
                    onClick = {
                        isBusy = true
                        scope.launch {
                            val res = entitlementRepository.activateSignedLicense(licenseInput)
                            isBusy = false
                            if (res is PurchaseOutcome.Activated) {
                                showLicenseDialog = false
                                licenseInput = ""
                            }
                        }
                    },
                ) {
                    Text(stringResource(R.string.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLicenseDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showManualDialog && !isPlayChannel) {
        val isAr = Locale.getDefault().language.startsWith("ar", ignoreCase = true)
        val enabledRails = remember(directMethods) {
            directMethods?.transferMethods?.filter { it.enabled }.orEmpty()
        }
        val lockedOrder = activeTransferOrder
        val selectedRail: DirectTransferMethodInfo? =
            lockedOrder?.rail
                ?: enabledRails.firstOrNull { it.id == selectedRailId }
                ?: enabledRails.firstOrNull()
        val generalInstructions =
            if (isAr) directMethods?.manualInstructionsAr?.ifBlank { directMethods?.manualInstructionsEn.orEmpty() }
            else directMethods?.manualInstructionsEn?.ifBlank { directMethods?.manualInstructionsAr.orEmpty() }
        val railInstructions =
            selectedRail?.displayInstructions(isAr)?.takeIf { it.isNotBlank() } ?: generalInstructions

        AlertDialog(
            onDismissRequest = { if (!isBusy) showManualDialog = false },
            icon = { Icon(Icons.Outlined.Payment, null) },
            title = {
                Text(
                    stringResource(
                        if (lockedOrder == null && enabledRails.isNotEmpty())
                            R.string.pro_direct_wizard_step1_title
                        else R.string.pro_direct_wizard_step2_title
                    )
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (lockedOrder == null && enabledRails.isNotEmpty()) {
                        enabledRails.forEach { rail ->
                            val isSelected = rail.id == (selectedRail?.id ?: "")
                            Surface(
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            selectedRailId = rail.id
                                            transferMethod = rail.displayName(isAr)
                                        },
                                shape = RoundedCornerShape(14.dp),
                                color =
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                                border =
                                    BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color =
                                            if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    ),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rail.displayName(isAr),
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (rail.currency.isNotBlank()) {
                                            Text(
                                                text = rail.currency,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        if (lockedOrder != null) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${stringResource(R.string.pro_direct_order_code)}: ${lockedOrder.orderCode}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        TextButton(
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(lockedOrder.orderCode))
                                                ToastUtil.makeToast(R.string.pro_direct_copied)
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(stringResource(R.string.pro_direct_copy), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    Text(
                                        text = "${stringResource(R.string.pro_direct_amount_locked)}: $${"%.2f".format(Locale.US, lockedOrder.amountUsdCents / 100.0)} USD",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val acct = selectedRail?.accountIdentifier.orEmpty()
                                    if (acct.isNotBlank()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = stringResource(R.string.pro_direct_receiver_account),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Text(
                                                    text = acct,
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                            TextButton(
                                                onClick = {
                                                    clipboardManager.setText(AnnotatedString(acct))
                                                    ToastUtil.makeToast(R.string.pro_direct_copied)
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            ) {
                                                Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(14.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(stringResource(R.string.pro_direct_copy), style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    val holder = selectedRail?.accountHolderName.orEmpty()
                                    if (holder.isNotBlank()) {
                                        Text(
                                            text = "${stringResource(R.string.pro_direct_receiver_name)}: $holder",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        if (!railInstructions.isNullOrBlank()) {
                            Text(
                                text = railInstructions,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        OutlinedTextField(
                            value = payerName,
                            onValueChange = { payerName = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.pro_local_payer_name)) },
                            singleLine = true,
                        )
                        OutlinedTextField(
                            value = payerContact,
                            onValueChange = { payerContact = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.pro_local_payer_contact)) },
                            singleLine = true,
                        )
                        if (enabledRails.isEmpty()) {
                            OutlinedTextField(
                                value = transferMethod,
                                onValueChange = { transferMethod = it },
                                modifier = Modifier.fillMaxWidth(),
                                label = { Text(stringResource(R.string.pro_local_method)) },
                                singleLine = true,
                            )
                        }
                        OutlinedTextField(
                            value = transferRef,
                            onValueChange = { transferRef = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.pro_local_ref_code)) },
                            singleLine = true,
                        )
                    }
                }
            },
            confirmButton = {
                if (lockedOrder == null && enabledRails.isNotEmpty()) {
                    Button(
                        enabled = !isBusy && selectedRail != null,
                        onClick = {
                            val targetId = selectedProduct?.productId ?: ProProductId.PRO_YEARLY
                            val railId = selectedRail?.id ?: return@Button
                            isBusy = true
                            scope.launch {
                                when (
                                    val res =
                                        entitlementRepository.createDirectTransferOrder(
                                            productId = targetId,
                                            methodId = railId,
                                        )
                                ) {
                                    is DirectCheckoutOutcome.TransferOrderCreated -> {
                                        activeTransferOrder = res
                                        transferMethod =
                                            res.rail?.displayName(isAr)
                                                ?: selectedRail?.displayName(isAr).orEmpty()
                                    }
                                    is DirectCheckoutOutcome.Unavailable -> {
                                        ToastUtil.makeToast(
                                            BillingErrorSanitizer.sanitizeUserMessage(
                                                res.reason,
                                                context.getString(R.string.pro_checkout_unavailable_toast),
                                            )
                                        )
                                    }
                                    else -> Unit
                                }
                                isBusy = false
                            }
                        },
                    ) {
                        Text(stringResource(R.string.pro_direct_create_order))
                    }
                } else {
                    Button(
                        enabled =
                            !isBusy &&
                                payerName.trim().length >= 2 &&
                                payerContact.trim().length >= 3 &&
                                transferRef.trim().length >= 3,
                        onClick = {
                            val targetId = lockedOrder?.productId ?: selectedProduct?.productId ?: ProProductId.PRO_YEARLY
                            isBusy = true
                            scope.launch {
                                when (
                                    val res =
                                        entitlementRepository.submitDirectManualTransfer(
                                            productId = targetId,
                                            payerName = payerName,
                                            payerContact = payerContact,
                                            methodLabel = transferMethod.ifBlank { selectedRail?.displayName(isAr) ?: "Transfer" },
                                            referenceCode = transferRef,
                                            orderCode = lockedOrder?.orderCode.orEmpty(),
                                            methodId = selectedRail?.id.orEmpty(),
                                        )
                                ) {
                                    is DirectCheckoutOutcome.ManualSubmitted -> {
                                        showManualDialog = false
                                        activeTransferOrder = null
                                        payerName = ""
                                        payerContact = ""
                                        transferRef = ""
                                        ToastUtil.makeToast(R.string.pro_local_submitted)
                                    }
                                    is DirectCheckoutOutcome.DuplicateReference -> {
                                        ToastUtil.makeToast(R.string.pro_local_duplicate_ref)
                                    }
                                    is DirectCheckoutOutcome.Unavailable -> {
                                        ToastUtil.makeToast(
                                            BillingErrorSanitizer.sanitizeUserMessage(
                                                res.reason,
                                                context.getString(R.string.pro_checkout_unavailable_toast),
                                            )
                                        )
                                    }
                                    else -> Unit
                                }
                                isBusy = false
                            }
                        },
                    ) {
                        Text(stringResource(R.string.confirm))
                    }
                }
            },
            dismissButton = {
                if (lockedOrder != null) {
                    TextButton(enabled = !isBusy, onClick = { activeTransferOrder = null }) {
                        Text(stringResource(R.string.pro_direct_back_to_rails))
                    }
                } else {
                    TextButton(enabled = !isBusy, onClick = { showManualDialog = false }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            },
        )
    }
}

@Composable
private fun DirectOrdersHistoryCard(
    orders: List<ClientTransferOrderStatus>,
    isSyncing: Boolean,
    onRefresh: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .cinematicGlass(cornerRadius = 20.dp, accentGlowAlpha = 0.08f)
                .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pro_direct_orders_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
                enabled = !isSyncing,
                onClick = onRefresh,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.pro_sync_refresh), style = MaterialTheme.typography.labelSmall)
            }
        }
        orders.take(5).forEach { order ->
            val statusLabelRes =
                when (order.status.uppercase(Locale.US)) {
                    "AWAITING_TRANSFER" -> R.string.pro_order_status_awaiting
                    "APPROVED" -> R.string.pro_order_status_approved
                    "REJECTED" -> R.string.pro_order_status_rejected
                    "EXPIRED" -> R.string.pro_order_status_expired
                    else -> R.string.pro_order_status_pending
                }
            val badgeTint =
                when (order.status.uppercase(Locale.US)) {
                    "APPROVED" -> Color(0xFF10B981)
                    "REJECTED", "EXPIRED" -> MaterialTheme.colorScheme.error
                    "AWAITING_TRANSFER" -> MaterialTheme.colorScheme.primary
                    else -> Color(0xFFF59E0B)
                }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = order.orderCode.ifBlank { order.referenceCode },
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeTint.copy(alpha = 0.16f),
                        ) {
                            Text(
                                text = stringResource(statusLabelRes),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = badgeTint,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "${order.methodLabel} · $${"%.2f".format(Locale.US, order.amountUsdCents / 100.0)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (order.rejectionReason.isNotBlank()) {
                        Text(
                            text = order.rejectionReason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuotaProgressRow(label: String, used: Int, limit: Int) {
    val safeLimit = limit.coerceAtLeast(1)
    val fraction = (used.toFloat() / safeLimit.toFloat()).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "$used / $limit",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color =
                    if (used >= limit) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
            )
        }
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
        )
    }
}

@Composable
private fun SubscriptionManagementCard(
    state: EntitlementState,
    isPlayChannel: Boolean,
    isSyncing: Boolean,
    onSyncClick: () -> Unit,
    onManagePlayClick: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .cinematicGlass(cornerRadius = 20.dp, accentGlowAlpha = 0.14f)
                .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (state) {
            is EntitlementState.Pro -> {
                val sourceRes =
                    when (state.source) {
                        EntitlementSource.PLAY_BILLING_LOCAL,
                        EntitlementSource.PLAY_BILLING_SERVER_VERIFIED -> R.string.pro_source_play
                        EntitlementSource.SERVER_SUBSCRIPTION_SYNC -> R.string.pro_source_server
                        EntitlementSource.DIRECT_SIGNED_LICENSE -> R.string.pro_source_license
                        EntitlementSource.ADMIN_VIP_GRANT -> R.string.pro_source_vip
                        EntitlementSource.NONE -> R.string.pro_status_free
                    }
                val expiryFormatted =
                    remember(state.expiresAtMs) {
                        state.expiresAtMs?.let {
                            DateFormat.getDateInstance(DateFormat.MEDIUM, Locale.getDefault())
                                .format(Date(it))
                        }
                    }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(sourceRes),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (state.isInOfflineGrace) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.pro_offline_grace_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    } else if (state.orderIdMasked.isNotBlank()) {
                        Text(
                            text = "#${state.orderIdMasked}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (expiryFormatted != null) {
                    Text(
                        text = stringResource(R.string.pro_expires_on, expiryFormatted),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = onSyncClick,
                        enabled = !isSyncing,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.pro_sync_refresh), maxLines = 1)
                    }
                    if (isPlayChannel) {
                        OutlinedButton(
                            onClick = onManagePlayClick,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Outlined.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.pro_manage_subscription), maxLines = 1)
                        }
                    }
                }
            }
            EntitlementState.VerificationPending -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HourglassTop,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.billing_notice_pending_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Text(
                    text = stringResource(R.string.billing_notice_pending_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onSyncClick,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pro_sync_refresh))
                }
            }
            is EntitlementState.Revoked -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.billing_notice_revoked_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Text(
                    text =
                        BillingErrorSanitizer.sanitizeUserMessage(
                            state.reason,
                            stringResource(R.string.pro_subscription_inactive_safe),
                        ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onSyncClick,
                    enabled = !isSyncing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.pro_sync_refresh))
                }
            }
            EntitlementState.Free -> Unit
        }
    }
}

@Composable
private fun PlanOptionCard(
    product: BillingProduct,
    selected: Boolean,
    isCurrentPlan: Boolean = false,
    onClick: () -> Unit,
) {
    val titleRes =
        when (product.productId) {
            ProProductId.PRO_YEARLY -> R.string.pro_plan_yearly
            ProProductId.PLUS_YEARLY -> R.string.pro_plan_plus_yearly
            ProProductId.PLUS_MONTHLY -> R.string.pro_plan_plus_monthly
            else -> R.string.pro_plan_monthly
        }
    val subBadgeRes =
        when (product.productId) {
            ProProductId.PRO_YEARLY -> R.string.pro_badge_best_value
            ProProductId.PLUS_YEARLY -> R.string.pro_badge_plus_value
            else -> null
        }

    Surface(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color =
            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.85f),
        border =
            BorderStroke(
                width = if (selected) 2.dp else 1.dp,
                color =
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color =
                            if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                    )
                    if (isCurrentPlan) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = stringResource(R.string.pro_active_plan_badge),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    } else if (product.hasFreeTrial) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.pro_badge_trial),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (subBadgeRes != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(subBadgeRes),
                        style = MaterialTheme.typography.labelSmall,
                        color =
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = "${product.formattedPrice}${product.billingPeriodLabel}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                color =
                    if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
