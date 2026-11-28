package com.brexa.app.ui.screens

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.brexa.app.R
import com.brexa.app.data.local.entity.AccountEntity
import com.brexa.app.data.local.entity.CurrencyEntity
import com.brexa.app.data.local.entity.TransactionEntity
import com.brexa.app.presentation.BrexaViewModel
import com.brexa.app.ui.components.BrutalistBadge
import com.brexa.app.ui.components.BrutalistButton
import com.brexa.app.ui.components.BrutalistCard
import com.brexa.app.ui.components.BrutalistTextField
import com.brexa.app.ui.components.EditableTransactionConceptSection
import com.brexa.app.ui.components.OnboardingTour
import com.brexa.app.ui.theme.*
import com.brexa.app.ui.util.CurrencyFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AccountBreakdownItem(
    val account: AccountEntity,
    val currency: CurrencyEntity,
    val nativeBalance: Double,
    val usdEquivalent: Double,
    val percentage: Double
)

private data class CurrencyBreakdownItem(
    val currency: CurrencyEntity,
    val nativeSum: Double,
    val usdSum: Double,
    val percentage: Double,
    val accounts: List<AccountEntity>
)

@Composable
fun HomeScreen(
    viewModel: BrexaViewModel,
    onOpenTransactionForm: (String) -> Unit,
    onOpenAccountsManagement: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPendingExpenses: () -> Unit,
    onOpenTransactionHistory: () -> Unit = {},
    forceStartTour: Boolean = false,
    onTourDismissed: () -> Unit = {}
) {
    val totalUsd by viewModel.consolidatedUsdBalance.collectAsState()
    val accounts by viewModel.activeAccounts.collectAsState()
    val currencies by viewModel.allCurrencies.collectAsState()
    val baseCurrency by viewModel.baseCurrency.collectAsState()
    val recentTransactions by viewModel.recentTransactions.collectAsState()
    val allTransactions by viewModel.allTransactions.collectAsState()
    val isIncognito by viewModel.incognitoMode.collectAsState()
    val expenseCats by viewModel.expenseCategories.collectAsState()
    val incomeCats by viewModel.incomeCategories.collectAsState()
    val activePending by viewModel.activePendingExpenses.collectAsState()
    val totalPendingUsd by viewModel.totalPendingUsd.collectAsState()
    val realAvailableUsd by viewModel.realAvailableBalanceUsd.collectAsState()
    val projections by viewModel.pendingProjections.collectAsState()
    val categoryMap = remember(expenseCats, incomeCats) {
        (expenseCats + incomeCats).associateBy { it.id }
    }

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("brexa_prefs", Context.MODE_PRIVATE) }
    var showTour by remember {
        mutableStateOf(forceStartTour || !prefs.getBoolean("has_seen_onboarding_tour", false))
    }
    var tourStepIndex by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()

    var rootLayoutCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var totalCardCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var quickActionsCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var accountsHeaderCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    var totalCardRect by remember { mutableStateOf<Rect?>(null) }
    var quickActionsRect by remember { mutableStateOf<Rect?>(null) }
    var accountsHeaderRect by remember { mutableStateOf<Rect?>(null) }

    LaunchedEffect(forceStartTour) {
        if (forceStartTour) {
            tourStepIndex = 0
            showTour = true
        }
    }

    LaunchedEffect(showTour, tourStepIndex) {
        if (showTour) {
            val targetIdx = when (tourStepIndex) {
                0 -> 0 // Tarjeta Dinero Total
                1 -> 2 // Botones Rápidos (− GASTAR, + INGRESAR, ⇄ TRANSFERIR)
                2 -> 3 // Header Mis Cuentas / Gestionar
                else -> 0
            }
            try {
                listState.animateScrollToItem(targetIdx)
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(tourStepIndex, listState.firstVisibleItemScrollOffset, listState.firstVisibleItemIndex) {
        val root = rootLayoutCoordinates ?: return@LaunchedEffect
        if (!root.isAttached) return@LaunchedEffect
        totalCardCoordinates?.takeIf { it.isAttached }?.let { totalCardRect = root.localBoundingBoxOf(it) }
        quickActionsCoordinates?.takeIf { it.isAttached }?.let { quickActionsRect = root.localBoundingBoxOf(it) }
        accountsHeaderCoordinates?.takeIf { it.isAttached }?.let { accountsHeaderRect = root.localBoundingBoxOf(it) }
    }

    var selectedTxDetail by remember { mutableStateOf<TransactionEntity?>(null) }
    var showConfirmDeleteTx by remember { mutableStateOf(false) }

    val formatter = remember { CurrencyFormat.standardFormatter }
    val dateFormatter = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
    val fullDateFormatter = remember { SimpleDateFormat("dd 'de' MMMM, yyyy - HH:mm", Locale("es", "ES")) }

    // Moneda Base
    val baseCode = baseCurrency?.code ?: "USD"
    val baseSymbol = baseCurrency?.symbol ?: "$"

    // Desglose de patrimonio por cuenta y por moneda
    val currencyMap = remember(currencies) { currencies.associateBy { it.id } }

    val accountBreakdown = remember(accounts, currencies, totalUsd) {
        val included = accounts.filter { it.includeInTotal && !it.isArchived }
        included.mapNotNull { acc ->
            val curr = currencyMap[acc.currencyId]
                ?: currencies.find { it.code.equals(acc.currencyId, ignoreCase = true) }
            if (curr != null) {
                val rate = if (curr.rateToUsd > 0.0) curr.rateToUsd else 1.0
                val usdEq = if (curr.isBase) acc.currentBalance else acc.currentBalance / rate
                val pct = if (totalUsd > 0.0) (usdEq / totalUsd) * 100.0 else 0.0
                AccountBreakdownItem(
                    account = acc,
                    currency = curr,
                    nativeBalance = acc.currentBalance,
                    usdEquivalent = usdEq,
                    percentage = pct
                )
            } else null
        }.sortedByDescending { it.usdEquivalent }
    }

    val currencyBreakdown = remember(accounts, currencies, totalUsd) {
        val included = accounts.filter { it.includeInTotal && !it.isArchived }
        val grouped = included.groupBy { it.currencyId }
        currencies.mapNotNull { curr ->
            val accs = grouped[curr.id] ?: emptyList()
            if (accs.isNotEmpty()) {
                val nativeSum = accs.sumOf { it.currentBalance }
                val rate = if (curr.rateToUsd > 0.0) curr.rateToUsd else 1.0
                val usdSum = if (curr.isBase) nativeSum else nativeSum / rate
                val pct = if (totalUsd > 0.0) (usdSum / totalUsd) * 100.0 else 0.0
                CurrencyBreakdownItem(
                    currency = curr,
                    nativeSum = nativeSum,
                    usdSum = usdSum,
                    percentage = pct,
                    accounts = accs
                )
            } else null
        }.sortedWith(
            compareByDescending<CurrencyBreakdownItem> { it.currency.isBase }
                .thenByDescending { it.usdSum }
        )
    }
    var showBreakdownModal by remember { mutableStateOf(false) }
    var showBudgetModal by remember { mutableStateOf(false) }
    val budgetInfo by viewModel.monthlyBudgetInfo.collectAsState()

    // Manejo de gesto/botón atrás para modales internos en HomeScreen
    val isAnyModalOpen = selectedTxDetail != null || showBreakdownModal || showBudgetModal || showTour
    BackHandler(enabled = isAnyModalOpen) {
        when {
            showTour -> {
                showTour = false
                onTourDismissed()
            }
            showConfirmDeleteTx -> showConfirmDeleteTx = false
            selectedTxDetail != null -> {
                selectedTxDetail = null
                showConfirmDeleteTx = false
            }
            showBreakdownModal -> showBreakdownModal = false
            showBudgetModal -> showBudgetModal = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { root ->
                rootLayoutCoordinates = root
                totalCardCoordinates?.takeIf { it.isAttached }?.let { totalCardRect = root.localBoundingBoxOf(it) }
                quickActionsCoordinates?.takeIf { it.isAttached }?.let { quickActionsRect = root.localBoundingBoxOf(it) }
                accountsHeaderCoordinates?.takeIf { it.isAttached }?.let { accountsHeaderRect = root.localBoundingBoxOf(it) }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BackgroundBase)
        ) {
            // --- 1. BARRA SUPERIOR ESTILO BINANCE ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BackgroundBase)
                    .border(width = 0.8.dp, color = BorderSolid)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF0E1116))
                            .padding(2.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.logo_brexa),
                            contentDescription = "Brexa",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "BREXA",
                        style = BrexaTypography.titleLarge.copy(
                            color = TextPrimary,
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp,
                            letterSpacing = 1.sp
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    // Botón Incógnito
                    BrutalistBadge(
                        text = if (isIncognito) "👁 OCULTO" else "👁 VISIBLE",
                        backgroundColor = if (isIncognito) ExpenseRed.copy(alpha = 0.12f) else SurfaceCard,
                        contentColor = if (isIncognito) ExpenseRed else TextSecondary,
                        borderColor = if (isIncognito) ExpenseRed.copy(alpha = 0.3f) else BorderSolid,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable { viewModel.toggleIncognito() }
                    )
                    // Botón Detalles
                    BrutalistBadge(
                        text = "📊 DETALLES",
                        backgroundColor = SurfaceCard,
                        contentColor = TextPrimary,
                        borderColor = BorderSolid,
                        shape = RoundedCornerShape(20.dp),
                        fontSize = 11.5.sp,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.clickable { onOpenAnalytics() }
                    )
                    // Botón Ajustes
                    BrutalistBadge(
                        text = "⚙",
                        backgroundColor = SurfaceCard,
                        contentColor = TextPrimary,
                        borderColor = BorderSolid,
                        shape = CircleShape,
                        modifier = Modifier.clickable { onOpenSettings() }
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
            // --- 2. TARJETA PRINCIPAL: PATRIMONIO TOTAL CONSOLIDADO ---
            item {
                BrutalistCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                totalCardCoordinates = coords
                                rootLayoutCoordinates?.takeIf { it.isAttached }?.let { root ->
                                    totalCardRect = root.localBoundingBoxOf(coords)
                                }
                            }
                        },
                    backgroundColor = SurfaceCard,
                    borderColor = BorderSolid,
                    borderWidth = 1.dp,
                    shadowColor = Color.Transparent,
                    shadowOffset = 0.dp,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DINERO TOTAL",
                                style = BrexaTypography.labelMedium.copy(
                                    color = TextSecondary,
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                            BrutalistBadge(
                                text = "$baseCode BASE",
                                backgroundColor = BackgroundBase,
                                contentColor = TextSecondary,
                                borderColor = BorderSolid,
                                shape = RoundedCornerShape(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val bcvCurrency = remember(currencies) {
                            currencies.find { it.code.equals("Bs", ignoreCase = true) || it.code.equals("VES", ignoreCase = true) }
                        }
                        val copCurrency = remember(currencies) {
                            currencies.find { it.code.equals("COP", ignoreCase = true) }
                        }

                        // 1. Monto Total Consolidado (Clickeable directamente para ver el desglose patrimonial)
                        val balanceDisplay = if (isIncognito) "$baseSymbol •••••••" else "$baseSymbol ${formatter.format(totalUsd)}"
                        Text(
                            text = balanceDisplay,
                            style = BrexaTypography.displayLarge.copy(
                                color = TextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = if (balanceDisplay.length > 13) 24.sp else 30.sp
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable { showBreakdownModal = true }
                        )

                        // 2. PRESUPUESTO MENSUAL (HUD Adaptativo, Simétrico y Elegante)
                        Spacer(modifier = Modifier.height(10.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SurfaceCardElevated, RoundedCornerShape(12.dp))
                                .border(
                                    width = 1.dp,
                                    color = if (budgetInfo.isOverBudget) ExpenseRed else BorderSolid,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { showBudgetModal = true }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                // FILA 1: Contexto / Título + Badge de Modo
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .background(
                                                    color = if (budgetInfo.isOverBudget) ExpenseRed
                                                    else if (budgetInfo.budgetAmountUsd <= 0.0) TextMuted
                                                    else AccentGold,
                                                    shape = RoundedCornerShape(3.dp)
                                                )
                                        )
                                        Text(
                                            text = "PRESUPUESTO ${budgetInfo.monthName.uppercase()}",
                                            style = BrexaTypography.labelSmall.copy(
                                                color = TextSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    val modeBadgeColor = when {
                                        budgetInfo.budgetAmountUsd <= 0.0 -> TextMuted
                                        budgetInfo.mode == "AUTO" -> AccentTurquoise
                                        else -> TextSecondary
                                    }
                                    val modeBadgeText = when {
                                        budgetInfo.budgetAmountUsd <= 0.0 -> "SIN FIJAR"
                                        budgetInfo.mode == "AUTO" -> "AUTO ⚙"
                                        else -> "MANUAL ✎"
                                    }
                                    BrutalistBadge(
                                        text = modeBadgeText,
                                        backgroundColor = SurfaceCardInput,
                                        contentColor = modeBadgeColor,
                                        borderColor = BorderSolid,
                                        fontSize = 11.5.sp,
                                        shape = RoundedCornerShape(6.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }

                                // FILA 2: Barra de Progreso Continua
                                val progressRatio = if (budgetInfo.budgetAmountUsd > 0.0) {
                                    (budgetInfo.spentThisMonthUsd / budgetInfo.budgetAmountUsd).toFloat().coerceIn(0f, 1f)
                                } else 0f

                                val barColor = when {
                                    budgetInfo.isOverBudget -> ExpenseRed
                                    progressRatio > 0.85f -> ExpenseRed.copy(alpha = 0.85f)
                                    else -> AccentTurquoise
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(BorderSolid, RoundedCornerShape(3.dp))
                                ) {
                                    if (progressRatio > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxHeight()
                                                .fillMaxWidth(progressRatio)
                                                .background(barColor, RoundedCornerShape(3.dp))
                                        )
                                    }
                                }

                                // FILA 3: Métricas Financieras (Adaptativas, precisas y sin rupturas de línea)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val spentFormatted = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(budgetInfo.spentThisMonthUsd)}"
                                    val budgetFormatted = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(budgetInfo.budgetAmountUsd)}"

                                    // Lado Izquierdo: Gasto actual vs Presupuesto objetivo
                                    if (budgetInfo.budgetAmountUsd > 0.0) {
                                        Text(
                                            text = buildAnnotatedString {
                                                withStyle(SpanStyle(color = if (budgetInfo.isOverBudget) ExpenseRed else TextPrimary, fontWeight = FontWeight.Bold)) {
                                                    append(spentFormatted)
                                                }
                                                withStyle(SpanStyle(color = TextMuted, fontWeight = FontWeight.Normal)) {
                                                    append(" / ")
                                                    append(budgetFormatted)
                                                }
                                            },
                                            style = BrexaTypography.labelSmall.copy(fontSize = 12.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    } else {
                                        Text(
                                            text = "$spentFormatted gastados",
                                            style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    // Lado Derecho: Estado de Disponibilidad y Porcentaje consumido
                                    val percentInt = if (budgetInfo.budgetAmountUsd > 0.0) {
                                        ((budgetInfo.spentThisMonthUsd / budgetInfo.budgetAmountUsd) * 100).toInt()
                                    } else 0

                                    val rightStatusText = when {
                                        budgetInfo.budgetAmountUsd <= 0.0 -> "Configurar ➔"
                                        budgetInfo.isOverBudget -> {
                                            val excess = budgetInfo.spentThisMonthUsd - budgetInfo.budgetAmountUsd
                                            val excessFormatted = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(excess)}"
                                            "Excedido: $excessFormatted ($percentInt%)"
                                        }
                                        else -> {
                                            val remainingFormatted = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(budgetInfo.remainingUsd)}"
                                            "Libre: $remainingFormatted ($percentInt%)"
                                        }
                                    }

                                    val rightStatusColor = when {
                                        budgetInfo.budgetAmountUsd <= 0.0 -> AccentLime
                                        budgetInfo.isOverBudget -> ExpenseRed
                                        else -> AccentGreen
                                    }

                                    Text(
                                        text = rightStatusText,
                                        style = BrexaTypography.labelSmall.copy(
                                            color = rightStatusColor,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        val urgentPendingUsd = projections.total7DaysUsd
                        val hasOverdue = projections.overdueCount > 0
                        val hasDueSoon = projections.count7Days > 0

                        if (urgentPendingUsd > 0.0) {
                            val freeAvailableUsd = totalUsd - urgentPendingUsd
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(BorderSolid)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (hasOverdue) "SALDO LIBRE (RESTANDO VENCIDOS):" else "SALDO LIBRE (PRÓX. 7 DÍAS):",
                                    style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 12.sp)
                                )
                                Text(
                                    text = if (isIncognito) "$baseSymbol •••••••" else "$baseSymbol ${formatter.format(freeAvailableUsd)}",
                                    style = BrexaTypography.labelMedium.copy(
                                        color = if (freeAvailableUsd >= 0.0) IncomeGreen else ExpenseRed,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // --- 2.1 WIDGET ACCESO A PAGOS PENDIENTES ---
            item {
                val hasOverdue = projections.overdueCount > 0
                val hasDueSoon = projections.count7Days > 0
                val urgentPendingUsd = projections.total7DaysUsd

                BrutalistCard(
                    modifier = Modifier.fillMaxWidth(),
                    backgroundColor = SurfaceCard,
                    borderColor = if (hasOverdue) ExpenseRed else BorderSolid,
                    borderWidth = 1.dp,
                    onClick = onOpenPendingExpenses
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "PAGOS PENDIENTES",
                                    style = BrexaTypography.labelMedium.copy(
                                        color = if (hasOverdue) ExpenseRed else TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        letterSpacing = 0.5.sp
                                    )
                                )
                                when {
                                    hasOverdue -> {
                                        BrutalistBadge(
                                            text = "${projections.overdueCount} VENCIDO${if (projections.overdueCount > 1) "S" else ""}",
                                            backgroundColor = ExpenseRed.copy(alpha = 0.15f),
                                            contentColor = ExpenseRed,
                                            borderColor = ExpenseRed,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    hasDueSoon -> {
                                        BrutalistBadge(
                                            text = "${projections.count7Days} PRÓXIMOS",
                                            backgroundColor = AccentGold.copy(alpha = 0.15f),
                                            contentColor = AccentGold,
                                            borderColor = AccentGold,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    else -> {
                                        BrutalistBadge(
                                            text = "AL DÍA ✓",
                                            backgroundColor = IncomeGreen.copy(alpha = 0.15f),
                                            contentColor = IncomeGreen,
                                            borderColor = IncomeGreen,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            val nextItem = activePending.minByOrNull { it.dueDateTimestamp }
                            val subtitleText = when {
                                hasOverdue -> "${projections.overdueCount} pago(s) vencido(s) por registrar"
                                nextItem != null -> {
                                    val nextDateStr = SimpleDateFormat("dd MMM", Locale("es", "ES")).format(Date(nextItem.dueDateTimestamp))
                                    "Próximo vencimiento: $nextDateStr"
                                }
                                else -> "Todos tus compromisos fijos y variables al día"
                            }
                            Text(
                                text = subtitleText,
                                style = BrexaTypography.bodySmall,
                                color = TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (urgentPendingUsd > 0.0) {
                                Text(
                                    text = if (isIncognito) "•••••••" else "-$baseSymbol${formatter.format(urgentPendingUsd)}",
                                    style = BrexaTypography.labelMedium.copy(
                                        color = if (hasOverdue) ExpenseRed else AccentGold,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    )
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = "➔",
                                style = BrexaTypography.labelMedium.copy(
                                    color = AccentGold,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            )
                        }
                    }
                }
            }

            // --- 3. BOTONES DE ACCIÓN RÁPIDA (FILA 1: GASTO / INGRESO | FILA 2: TRANSFERIR) ---
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                quickActionsCoordinates = coords
                                rootLayoutCoordinates?.takeIf { it.isAttached }?.let { root ->
                                    quickActionsRect = root.localBoundingBoxOf(coords)
                                }
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // FILA 1: GASTAR (Rojo) e INGRESAR (Verde)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Botón Gasto (Rojo Financiero)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .background(ExpenseRed, RoundedCornerShape(12.dp))
                                .clickable { onOpenTransactionForm("EXPENSE") }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "− GASTAR",
                                style = BrexaTypography.labelLarge.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Botón Ingreso (Verde Financiero)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .background(IncomeGreen, RoundedCornerShape(12.dp))
                                .clickable { onOpenTransactionForm("INCOME") }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "+ INGRESAR",
                                style = BrexaTypography.labelLarge.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // FILA 2: TRANSFERIR (Ancho completo con acento Turquesa Neón que combina a la perfección)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .background(SurfaceCard, RoundedCornerShape(12.dp))
                            .border(1.dp, BorderSolid, RoundedCornerShape(12.dp))
                            .clickable { onOpenTransactionForm("EXCHANGE") }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "⇄",
                                style = BrexaTypography.titleMedium.copy(
                                    color = AccentTurquoise,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "TRANSFERIR ENTRE CUENTAS",
                                style = BrexaTypography.labelLarge.copy(
                                    color = TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    letterSpacing = 0.3.sp
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // --- 4. CARRUSEL DE CUENTAS ---
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) {
                                accountsHeaderCoordinates = coords
                                rootLayoutCoordinates?.takeIf { it.isAttached }?.let { root ->
                                    accountsHeaderRect = root.localBoundingBoxOf(coords)
                                }
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "MIS CUENTAS (${accounts.size}/11)",
                        style = BrexaTypography.labelLarge.copy(color = TextPrimary)
                    )
                    Text(
                        text = "GESTIONAR ➔",
                        style = BrexaTypography.labelMedium.copy(
                            color = AccentTurquoise,
                            fontWeight = FontWeight.Bold
                        ),
                        modifier = Modifier.clickable { onOpenAccountsManagement() }
                    )
                }
            }

            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(accounts) { account ->
                        val curr = currencies.find { it.id == account.currencyId }
                        val rate = curr?.rateToUsd ?: 1.0
                        val usdVal = if (rate > 0.0) account.currentBalance / rate else account.currentBalance

                        val iconRes = when (account.iconType) {
                            "CASH" -> R.drawable.ic_account_cash
                            "BANK" -> R.drawable.ic_account_bank
                            "CRYPTO" -> R.drawable.ic_account_crypto
                            else -> R.drawable.ic_account_general
                        }

                        BrutalistCard(
                            modifier = Modifier
                                .width(180.dp)
                                .height(130.dp),
                            backgroundColor = SurfaceCard,
                            borderColor = BorderSolid,
                            borderWidth = 1.dp
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        painter = painterResource(id = iconRes),
                                        contentDescription = account.name,
                                        tint = TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    BrutalistBadge(
                                        text = curr?.code ?: "USD",
                                        backgroundColor = BackgroundBase,
                                        contentColor = TextPrimary,
                                        borderColor = BorderSolid
                                    )
                                }

                                Column {
                                    Text(
                                        text = account.name.uppercase(),
                                        style = BrexaTypography.labelLarge.copy(
                                            fontSize = 12.sp,
                                            color = TextPrimary
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isIncognito) "••••••" else "${formatter.format(account.currentBalance)} ${curr?.symbol ?: ""}",
                                        style = BrexaTypography.titleLarge.copy(
                                            color = if (account.currentBalance < 0.0) ExpenseRed else TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (curr?.isBase == false) {
                                        Text(
                                            text = if (isIncognito) "≈ $baseSymbol •••" else "≈ $baseSymbol ${formatter.format(usdVal)} $baseCode",
                                            style = BrexaTypography.labelMedium.copy(
                                                color = TextSecondary,
                                                fontSize = 12.sp
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- 5. MOVIMIENTOS RECIENTES ---
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "HISTORIAL DE MOVIMIENTOS",
                        style = BrexaTypography.labelLarge.copy(color = TextPrimary)
                    )
                    if (allTransactions.isNotEmpty()) {
                        Text(
                            text = "VER TODO (${allTransactions.size}) ➔",
                            style = BrexaTypography.labelMedium.copy(
                                color = AccentTurquoise,
                                fontWeight = FontWeight.Bold
                            ),
                            modifier = Modifier
                                .clickable { onOpenTransactionHistory() }
                                .padding(vertical = 4.dp)
                        )
                    } else {
                        Text(
                            text = "0 REGISTROS",
                            style = BrexaTypography.labelMedium.copy(color = TextSecondary)
                        )
                    }
                }
            }

            if (allTransactions.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceCard, RectangleShape)
                            .border(1.5.dp, BorderSolid, RectangleShape)
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "SIN MOVIMIENTOS REGISTRADOS",
                                style = BrexaTypography.labelLarge.copy(color = TextSecondary)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Comienza registrando un gasto o ingreso arriba.",
                                style = BrexaTypography.labelMedium.copy(color = TextMuted)
                            )
                        }
                    }
                }
            } else {
                items(allTransactions.take(3)) { tx ->
                    val acc = accounts.find { it.id == tx.accountId }
                    val destAcc = tx.destinationAccountId?.let { id -> accounts.find { it.id == id } }
                    val cat = tx.categoryId?.let { categoryMap[it] }

                    val isAdjustment = tx.type == "BALANCE_ADJUSTMENT"
                    val adjIsIncrease = if (isAdjustment) {
                        if (tx.destinationReceivedAmount != null) {
                            tx.destinationReceivedAmount > 0
                        } else if (tx.note.contains("(-)") || tx.note.contains("(−)") || tx.note.contains("se restó") || tx.note.contains("bajó")) {
                            false
                        } else {
                            true
                        }
                    } else false

                    val badgeColor = when {
                        tx.type == "EXPENSE" -> ExpenseRed
                        tx.type == "INCOME" -> IncomeGreen
                        tx.type == "EXCHANGE" -> ExchangeBlue
                        isAdjustment && adjIsIncrease -> IncomeGreen
                        isAdjustment && !adjIsIncrease -> ExpenseRed
                        else -> AccentPurple
                    }

                    val typeLabel = when {
                        tx.type == "EXPENSE" -> "GASTO"
                        tx.type == "INCOME" -> "INGRESO"
                        tx.type == "EXCHANGE" -> "CAMBIO"
                        isAdjustment && adjIsIncrease -> "AJUSTE (+)"
                        isAdjustment && !adjIsIncrease -> "AJUSTE (−)"
                        else -> tx.type
                    }

                    BrutalistCard(
                        modifier = Modifier.fillMaxWidth(),
                        backgroundColor = SurfaceCard,
                        borderColor = BorderSolid,
                        onClick = {
                            selectedTxDetail = tx
                            showConfirmDeleteTx = false
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Izquierda: Badge y Concepto (con peso flexible y ellipsis)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    BrutalistBadge(
                                        text = typeLabel,
                                        backgroundColor = BackgroundBase,
                                        contentColor = badgeColor,
                                        borderColor = badgeColor,
                                        fontSize = 8.5.sp,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (tx.note.isNotEmpty()) tx.note else (cat?.name ?: if (tx.type == "EXCHANGE") "Transferencia entre cuentas" else "Sin descripción"),
                                        style = BrexaTypography.titleMedium.copy(
                                            color = TextPrimary,
                                            fontSize = 13.sp
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                val subtitle = buildAnnotatedString {
                                    withStyle(SpanStyle(color = TextMuted)) {
                                        append(acc?.name ?: "Cuenta")
                                        if (destAcc != null) append(" ➔ ${destAcc.name}")
                                    }
                                    if (tx.type == "EXCHANGE" && tx.implicitExchangeRate != null && tx.implicitExchangeRate > 0.0) {
                                        val destCurr = currencies.find { it.id == destAcc?.currencyId }
                                        val destCurrCode = destCurr?.code ?: ""
                                        val isSrcDollar = tx.currencyCode.uppercase() in listOf("USD", "USDT", "USDC")
                                        val isDestDollar = destCurrCode.uppercase() in listOf("USD", "USDT", "USDC")
                                        val rateSummary = when {
                                            !isSrcDollar && isDestDollar -> "1 $destCurrCode = ${CurrencyFormat.formatRate(tx.implicitExchangeRate)} ${tx.currencyCode}"
                                            else -> "1 ${tx.currencyCode} = ${CurrencyFormat.formatRate(tx.implicitExchangeRate)} $destCurrCode"
                                        }
                                        withStyle(SpanStyle(color = TextMuted)) { append(" • ") }
                                        withStyle(SpanStyle(color = ExchangeBlue, fontWeight = FontWeight.Bold)) { append(rateSummary) }
                                    }
                                    if (cat != null) {
                                        withStyle(SpanStyle(color = TextMuted)) { append(" • ") }
                                        withStyle(SpanStyle(color = AccentLime)) { append(cat.name) }
                                    }
                                    withStyle(SpanStyle(color = TextMuted)) {
                                        append(" • ")
                                        append(dateFormatter.format(Date(tx.dateTimestamp)))
                                    }
                                }
                                Text(
                                    text = subtitle,
                                    style = BrexaTypography.labelMedium.copy(fontSize = 12.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            // Derecha: Cifras bimonetarias
                            Column(horizontalAlignment = Alignment.End, modifier = Modifier.wrapContentWidth()) {
                                val prefix = when {
                                    tx.type == "EXPENSE" -> "− "
                                    tx.type == "INCOME" -> "+ "
                                    tx.type == "EXCHANGE" -> "⇄ "
                                    isAdjustment && adjIsIncrease -> "+ "
                                    isAdjustment && !adjIsIncrease -> "− "
                                    else -> ""
                                }
                                val amountColor = when {
                                    tx.type == "EXPENSE" -> ExpenseRed
                                    tx.type == "INCOME" -> IncomeGreen
                                    isAdjustment && adjIsIncrease -> IncomeGreen
                                    isAdjustment && !adjIsIncrease -> ExpenseRed
                                    else -> TextPrimary
                                }
                                Text(
                                    text = if (isIncognito) "••••••" else "$prefix${formatter.format(tx.nativeAmount)} ${tx.currencyCode}",
                                    style = BrexaTypography.labelLarge.copy(
                                        color = amountColor,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val secondaryLine = if (isIncognito) {
                                    "••••••"
                                } else if (tx.type == "EXCHANGE" && tx.destinationReceivedAmount != null) {
                                    val destCurr = currencies.find { it.id == destAcc?.currencyId }
                                    "➔ ${formatter.format(tx.destinationReceivedAmount)} ${destCurr?.code ?: ""}"
                                } else {
                                    "≈ $baseSymbol ${formatter.format(tx.usdEquivalent)} $baseCode"
                                }
                                Text(
                                    text = secondaryLine,
                                    style = BrexaTypography.labelMedium.copy(
                                        color = if (tx.type == "EXCHANGE") IncomeGreen else AccentLime,
                                        fontSize = 12.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    BrutalistButton(
                        text = "VER HISTORIAL COMPLETO (${allTransactions.size} REGISTROS) ➔",
                        onClick = onOpenTransactionHistory,
                        containerColor = SurfaceCard,
                        contentColor = AccentLime,
                        borderColor = AccentLime,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    // Modal de Detalle de Movimiento
    if (selectedTxDetail != null) {
        val tx = selectedTxDetail!!
        val acc = accounts.find { it.id == tx.accountId }
        val destAcc = tx.destinationAccountId?.let { id -> accounts.find { it.id == id } }
        val cat = tx.categoryId?.let { categoryMap[it] }

        val isAdjustment = tx.type == "BALANCE_ADJUSTMENT"
        val adjIsIncrease = if (isAdjustment) {
            if (tx.destinationReceivedAmount != null) {
                tx.destinationReceivedAmount > 0
            } else if (tx.note.contains("(-)") || tx.note.contains("(−)") || tx.note.contains("se restó") || tx.note.contains("bajó")) {
                false
            } else {
                true
            }
        } else false

        val badgeColor = when {
            tx.type == "EXPENSE" -> ExpenseRed
            tx.type == "INCOME" -> IncomeGreen
            tx.type == "EXCHANGE" -> ExchangeBlue
            isAdjustment && adjIsIncrease -> IncomeGreen
            isAdjustment && !adjIsIncrease -> ExpenseRed
            else -> AccentPurple
        }

        val typeLabel = when {
            tx.type == "EXPENSE" -> "GASTO"
            tx.type == "INCOME" -> "INGRESO"
            tx.type == "EXCHANGE" -> "TRANSFERENCIA"
            isAdjustment && adjIsIncrease -> "AJUSTE (+)"
            isAdjustment && !adjIsIncrease -> "AJUSTE (−)"
            else -> tx.type
        }

        val prefix = when {
            tx.type == "EXPENSE" -> "− "
            tx.type == "INCOME" -> "+ "
            tx.type == "EXCHANGE" -> "⇄ "
            isAdjustment && adjIsIncrease -> "+ "
            isAdjustment && !adjIsIncrease -> "− "
            else -> ""
        }

        val amountColor = when {
            tx.type == "EXPENSE" -> ExpenseRed
            tx.type == "INCOME" -> IncomeGreen
            isAdjustment && adjIsIncrease -> IncomeGreen
            isAdjustment && !adjIsIncrease -> ExpenseRed
            else -> TextPrimary
        }

        AlertDialog(
            onDismissRequest = {
                selectedTxDetail = null
                showConfirmDeleteTx = false
            },
            shape = RectangleShape,
            containerColor = SurfaceCard,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DETALLE DE MOVIMIENTO",
                        style = BrexaTypography.titleLarge.copy(color = AccentLime, fontSize = 14.sp),
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    BrutalistBadge(
                        text = typeLabel,
                        backgroundColor = BackgroundBase,
                        contentColor = badgeColor,
                        borderColor = badgeColor,
                        fontSize = 8.5.sp,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Tarjeta de Cifras
                    if (tx.type == "EXCHANGE" && tx.destinationReceivedAmount != null) {
                        val destCurr = currencies.find { it.id == destAcc?.currencyId }
                        val destCurrCode = destCurr?.code ?: ""
                        val isSrcDollar = tx.currencyCode.uppercase() in listOf("USD", "USDT", "USDC")
                        val isDestDollar = destCurrCode.uppercase() in listOf("USD", "USDT", "USDC")
                        val rateText = if (tx.implicitExchangeRate != null && tx.implicitExchangeRate > 0.0) {
                            when {
                                !isSrcDollar && isDestDollar -> "1 $destCurrCode = ${CurrencyFormat.formatRate(tx.implicitExchangeRate)} ${tx.currencyCode}"
                                else -> "1 ${tx.currencyCode} = ${CurrencyFormat.formatRate(tx.implicitExchangeRate)} $destCurrCode"
                            }
                        } else null

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundBase, RectangleShape)
                                .border(1.5.dp, ExchangeBlue, RectangleShape)
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(text = "ENTREGADO (ORIGEN)", style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp))
                                    Text(
                                        text = "− ${formatter.format(tx.nativeAmount)} ${tx.currencyCode}",
                                        style = BrexaTypography.titleMedium.copy(color = ExpenseRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    )
                                }
                                Text(text = "➔", style = BrexaTypography.titleLarge.copy(color = ExchangeBlue, fontSize = 20.sp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(text = "RECIBIDO (DESTINO)", style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp))
                                    Text(
                                        text = "+ ${formatter.format(tx.destinationReceivedAmount)} $destCurrCode",
                                        style = BrexaTypography.titleMedium.copy(color = IncomeGreen, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    )
                                }
                            }

                            if (rateText != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(SurfaceCard, RectangleShape)
                                        .border(1.dp, BorderSolid, RectangleShape)
                                        .padding(vertical = 6.dp, horizontal = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "TASA APLICADA: $rateText",
                                        style = BrexaTypography.labelMedium.copy(
                                            color = AccentLime,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "≈ $baseSymbol ${formatter.format(tx.usdEquivalent)} $baseCode",
                                style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp)
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundBase, RectangleShape)
                                .border(1.5.dp, BorderSolid, RectangleShape)
                                .padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "$prefix${formatter.format(tx.nativeAmount)} ${tx.currencyCode}",
                                style = BrexaTypography.titleLarge.copy(
                                    color = amountColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "≈ $baseSymbol ${formatter.format(tx.usdEquivalent)} $baseCode",
                                style = BrexaTypography.labelLarge.copy(
                                    color = AccentLime,
                                    fontSize = 13.sp
                                )
                            )
                            if (tx.currencyCode != baseCode) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Tasa de cotización: 1 $baseCode = ${CurrencyFormat.formatRate(tx.exchangeRate)} ${tx.currencyCode}",
                                    style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp)
                                )
                            }
                        }
                    }

                    // Indicador y botón interactivo para Ajustes de Saldo
                    if (isAdjustment) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundBase, RectangleShape)
                                .border(1.dp, BorderSolid, RectangleShape)
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (adjIsIncrease) "✓ ESTE MONTO SE SUMÓ AL SALDO" else "− ESTE MONTO SE RESTÓ DEL SALDO",
                                        style = BrexaTypography.labelSmall.copy(
                                            color = if (adjIsIncrease) IncomeGreen else ExpenseRed,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp
                                        )
                                    )
                                    Text(
                                        text = if (adjIsIncrease) "Toca si en realidad querías restar (−)" else "Toca si en realidad querías sumar (+)",
                                        style = BrexaTypography.bodySmall.copy(color = TextMuted, fontSize = 12.sp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                BrutalistBadge(
                                    text = if (adjIsIncrease) "CAMBIAR A (−)" else "CAMBIAR A (+)",
                                    backgroundColor = BackgroundBase,
                                    contentColor = AccentLime,
                                    borderColor = AccentLime,
                                    fontSize = 8.5.sp,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.clickable {
                                        viewModel.toggleAdjustmentSign(
                                            transactionId = tx.id,
                                            onSuccess = { updated ->
                                                selectedTxDetail = updated
                                            }
                                        )
                                    }
                                )
                            }
                        }
                    }

                    // Concepto / Nota completa editable
                    EditableTransactionConceptSection(
                        transactionId = tx.id,
                        currentNote = tx.note,
                        fallbackLabel = cat?.name ?: "Sin descripción",
                        onSaveNote = { newNote ->
                            viewModel.updateTransactionNote(
                                transactionId = tx.id,
                                newNote = newNote,
                                onSuccess = { updated ->
                                    selectedTxDetail = updated
                                }
                            )
                        }
                    )

                    // Cuenta y Categoría
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (destAcc != null) "ORIGEN ➔ DESTINO" else "CUENTA",
                                style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp, letterSpacing = 0.5.sp)
                            )
                            Text(
                                text = "${acc?.name ?: "Cuenta"} ${if (destAcc != null) "➔ ${destAcc.name}" else ""}",
                                style = BrexaTypography.bodyMedium.copy(color = TextPrimary)
                            )
                        }

                        if (cat != null) {
                            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "CATEGORÍA",
                                    style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp, letterSpacing = 0.5.sp)
                                )
                                Text(
                                    text = cat.name,
                                    style = BrexaTypography.bodyMedium.copy(
                                        color = AccentLime,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                        }
                    }

                    // Fecha y Hora
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "FECHA Y HORA",
                            style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp, letterSpacing = 0.5.sp)
                        )
                        Text(
                            text = fullDateFormatter.format(Date(tx.dateTimestamp)),
                            style = BrexaTypography.bodySmall.copy(color = TextSecondary)
                        )
                    }

                    // Sección de Confirmación para Reversión / Borrado si se pulsa eliminar
                    if (showConfirmDeleteTx) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundBase, RectangleShape)
                                .border(1.5.dp, ExpenseRed, RectangleShape)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "¿CONFIRMAS REVERTIR Y ELIMINAR ESTE MOVIMIENTO?",
                                style = BrexaTypography.labelMedium.copy(color = ExpenseRed, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "El saldo de ${acc?.name ?: "la cuenta"} se restaurará automáticamente de forma inversa.",
                                style = BrexaTypography.labelSmall.copy(color = TextPrimary, fontSize = 12.sp)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                BrutalistBadge(
                                    text = "SÍ, ELIMINAR Y REVERTIR",
                                    backgroundColor = ExpenseRed,
                                    contentColor = Color.Black,
                                    borderColor = ExpenseRed,
                                    modifier = Modifier.clickable {
                                        viewModel.deleteTransaction(tx.id) {
                                            selectedTxDetail = null
                                            showConfirmDeleteTx = false
                                        }
                                    }
                                )
                                BrutalistBadge(
                                    text = "CANCELAR",
                                    backgroundColor = BackgroundBase,
                                    contentColor = TextSecondary,
                                    borderColor = BorderSolid,
                                    modifier = Modifier.clickable { showConfirmDeleteTx = false }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!showConfirmDeleteTx) {
                    BrutalistBadge(
                        text = "🗑 ELIMINAR",
                        backgroundColor = BackgroundBase,
                        contentColor = ExpenseRed,
                        borderColor = ExpenseRed,
                        modifier = Modifier.clickable { showConfirmDeleteTx = true }
                    )
                }
            },
            dismissButton = {
                BrutalistBadge(
                    text = "CERRAR",
                    backgroundColor = BackgroundBase,
                    contentColor = TextPrimary,
                    borderColor = BorderSolid,
                    modifier = Modifier.clickable {
                        selectedTxDetail = null
                        showConfirmDeleteTx = false
                    }
                )
            }
        )
    }

    // Modal Neobrutalista de Distribución de Patrimonio (Cuentas + Monedas)
    if (showBreakdownModal) {
        var breakdownTab by remember { mutableStateOf("CUENTAS") } // "CUENTAS" | "MONEDAS"

        AlertDialog(
            onDismissRequest = { showBreakdownModal = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = SurfaceCardElevated,
            tonalElevation = 0.dp,
            modifier = Modifier.border(1.dp, BorderSolid, RoundedCornerShape(16.dp)),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "DISTRIBUCIÓN PATRIMONIAL",
                            style = BrexaTypography.titleLarge.copy(color = AccentTurquoise, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "TOTAL: ${if (isIncognito) "••••••" else "$baseSymbol ${formatter.format(totalUsd)} $baseCode"}",
                            style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 11.sp)
                        )
                    }
                    Text(
                        text = "✕",
                        style = BrexaTypography.titleMedium.copy(color = TextMuted),
                        modifier = Modifier
                            .clickable { showBreakdownModal = false }
                            .padding(4.dp)
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Selector de Pestañas: POR CUENTAS vs POR MONEDAS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrutalistBadge(
                            text = "🏦 POR CUENTAS (${accountBreakdown.size})",
                            backgroundColor = if (breakdownTab == "CUENTAS") AccentTurquoise else SurfaceCard,
                            contentColor = if (breakdownTab == "CUENTAS") Color(0xFF0E1116) else TextSecondary,
                            borderColor = if (breakdownTab == "CUENTAS") AccentTurquoise else BorderSolid,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { breakdownTab = "CUENTAS" },
                            fontSize = 12.sp,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 7.dp)
                        )

                        BrutalistBadge(
                            text = "💱 POR MONEDAS (${currencyBreakdown.size})",
                            backgroundColor = if (breakdownTab == "MONEDAS") AccentTurquoise else SurfaceCard,
                            contentColor = if (breakdownTab == "MONEDAS") Color(0xFF0E1116) else TextSecondary,
                            borderColor = if (breakdownTab == "MONEDAS") AccentTurquoise else BorderSolid,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { breakdownTab = "MONEDAS" },
                            fontSize = 12.sp,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(vertical = 7.dp)
                        )
                    }

                    if (breakdownTab == "CUENTAS") {
                        Text(
                            text = "Distribución exacta de tus fondos entre todas tus cuentas:",
                            style = BrexaTypography.bodySmall.copy(color = TextMuted, fontSize = 11.sp)
                        )

                        accountBreakdown.forEach { item ->
                            val isBaseAcc = item.currency.isBase
                            val brandColor = if (isBaseAcc) AccentTurquoise else TextSecondary

                            val iconRes = when (item.account.iconType) {
                                "CASH" -> R.drawable.ic_account_cash
                                "BANK" -> R.drawable.ic_account_bank
                                "CRYPTO" -> R.drawable.ic_account_crypto
                                else -> R.drawable.ic_account_general
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceCard, RoundedCornerShape(12.dp))
                                    .border(1.dp, BorderSolid, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(30.dp)
                                                .background(SurfaceCardInput, RoundedCornerShape(8.dp))
                                                .border(1.dp, if (isBaseAcc) AccentTurquoise.copy(alpha = 0.5f) else BorderSolid, RoundedCornerShape(8.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                painter = painterResource(id = iconRes),
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                                colorFilter = ColorFilter.tint(brandColor)
                                            )
                                        }

                                        Column {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Text(
                                                    text = item.account.name.uppercase(),
                                                    style = BrexaTypography.labelMedium.copy(
                                                        color = TextPrimary,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp
                                                    ),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                BrutalistBadge(
                                                    text = item.currency.code,
                                                    backgroundColor = SurfaceCardInput,
                                                    contentColor = TextSecondary,
                                                    borderColor = BorderSolid,
                                                    fontSize = 11.5.sp,
                                                    shape = RoundedCornerShape(6.dp),
                                                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }

                                            val nativeFormatted = if (isIncognito) "••••••"
                                                else "Saldo: ${formatter.format(item.nativeBalance)} ${item.currency.code}"
                                            Text(
                                                text = nativeFormatted,
                                                style = BrexaTypography.bodySmall.copy(color = TextMuted, fontSize = 12.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        val usdFormatted = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(item.usdEquivalent)}"
                                        Text(
                                            text = usdFormatted,
                                            style = BrexaTypography.labelLarge.copy(
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1f%%", item.percentage),
                                            style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 12.sp)
                                        )
                                    }
                                }

                                // Barra visual de porcentaje de patrimonio
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(SurfaceCardInput, RoundedCornerShape(2.dp))
                                ) {
                                    val progress = (item.percentage / 100.0).toFloat().coerceIn(0f, 1f)
                                    if (progress > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(progress)
                                                .fillMaxHeight()
                                                .background(if (isBaseAcc) AccentTurquoise else TextSecondary, RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = "Desglose consolidado agrupado por moneda activa:",
                            style = BrexaTypography.bodySmall.copy(color = TextMuted, fontSize = 11.sp)
                        )

                        currencyBreakdown.forEach { item ->
                            val isBase = item.currency.isBase

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SurfaceCard, RoundedCornerShape(12.dp))
                                    .border(1.dp, BorderSolid, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f, fill = false)
                                    ) {
                                        BrutalistBadge(
                                            text = item.currency.code,
                                            backgroundColor = SurfaceCardInput,
                                            contentColor = if (isBase) AccentTurquoise else TextSecondary,
                                            borderColor = if (isBase) AccentTurquoise.copy(alpha = 0.5f) else BorderSolid,
                                            fontSize = 12.sp,
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        Column {
                                            Text(
                                                text = item.currency.name,
                                                style = BrexaTypography.labelMedium.copy(
                                                    color = TextPrimary,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.5.sp
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            val accountsStr = item.accounts.joinToString(", ") { it.name }
                                            Text(
                                                text = if (item.accounts.size == 1) "En cuenta: $accountsStr" else "En ${item.accounts.size} cuentas: $accountsStr",
                                                style = BrexaTypography.bodySmall.copy(color = TextSecondary, fontSize = 12.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isIncognito) "••••••" else "Saldo: ${formatter.format(item.nativeSum)} ${item.currency.code}",
                                                style = BrexaTypography.bodySmall.copy(color = TextMuted, fontSize = 12.sp),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (isIncognito) "••••" else "$baseSymbol ${formatter.format(item.usdSum)}",
                                            style = BrexaTypography.labelLarge.copy(
                                                color = TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.1f%%", item.percentage),
                                            style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 12.sp)
                                        )
                                    }
                                }

                                // Barra visual de porcentaje de patrimonio
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .background(SurfaceCardInput, RoundedCornerShape(2.dp))
                                ) {
                                    val progress = (item.percentage / 100.0).toFloat().coerceIn(0f, 1f)
                                    if (progress > 0f) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(progress)
                                                .fillMaxHeight()
                                                .background(if (isBase) AccentTurquoise else TextSecondary, RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                BrutalistButton(
                    text = "ENTENDIDO",
                    onClick = { showBreakdownModal = false },
                    containerColor = AccentTurquoise,
                    contentColor = TextOnAccent,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    // Modal Neobrutalista de Configuración de Presupuesto Mensual
    if (showBudgetModal) {
        var selectedMode by remember { mutableStateOf(budgetInfo.mode) }
        var manualInput by remember {
            mutableStateOf(
                if (budgetInfo.budgetAmountUsd > 0.0) {
                    if (budgetInfo.budgetAmountUsd % 1.0 == 0.0) budgetInfo.budgetAmountUsd.toLong().toString()
                    else String.format(Locale.US, "%.2f", budgetInfo.budgetAmountUsd)
                } else if (budgetInfo.fixedExpensesTotalUsd + budgetInfo.variableExpensesTotalUsd > 0.0) {
                    String.format(Locale.US, "%.2f", budgetInfo.fixedExpensesTotalUsd + budgetInfo.variableExpensesTotalUsd)
                } else ""
            )
        }

        AlertDialog(
            onDismissRequest = { showBudgetModal = false },
            shape = RectangleShape,
            containerColor = SurfaceCard,
            tonalElevation = 0.dp,
            modifier = Modifier.border(2.dp, BorderSolid, RectangleShape),
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "PRESUPUESTO MENSUAL",
                            style = BrexaTypography.titleLarge.copy(color = AccentLime, fontSize = 15.sp)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "PERÍODO: ${budgetInfo.monthName.uppercase()}",
                            style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 10.5.sp)
                        )
                    }
                    Text(
                        text = "✕",
                        style = BrexaTypography.titleMedium.copy(color = TextMuted),
                        modifier = Modifier
                            .clickable { showBudgetModal = false }
                            .padding(4.dp)
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Estipula cuánto proyectas gastar en el mes. Brexa monitoreará tus compras en tiempo real para mantenerte al tanto:",
                        style = BrexaTypography.bodySmall.copy(color = TextSecondary, fontSize = 13.sp, lineHeight = 16.sp)
                    )

                    // Selector Neobrutalista de Modo: Automático vs Manual
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrutalistBadge(
                            text = "⚙ AUTOMÁTICO",
                            backgroundColor = if (selectedMode == "AUTO") AccentLime else SurfaceCardElevated,
                            contentColor = if (selectedMode == "AUTO") Color.Black else TextSecondary,
                            borderColor = if (selectedMode == "AUTO") AccentLime else BorderSolid,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedMode = "AUTO" },
                            fontSize = 10.5.sp,
                            contentPadding = PaddingValues(vertical = 8.dp)
                        )

                        BrutalistBadge(
                            text = "✎ MANUAL",
                            backgroundColor = if (selectedMode == "MANUAL") ExchangeBlue else SurfaceCardElevated,
                            contentColor = if (selectedMode == "MANUAL") Color.White else TextSecondary,
                            borderColor = if (selectedMode == "MANUAL") ExchangeBlue else BorderSolid,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedMode = "MANUAL" },
                            fontSize = 10.5.sp,
                            contentPadding = PaddingValues(vertical = 8.dp)
                        )
                    }

                    if (selectedMode == "AUTO") {
                        // Tarjeta de Desglose Automático
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BackgroundBase, RectangleShape)
                                .border(1.dp, BorderSolid, RectangleShape)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "CÁLCULO AUTOMÁTICO EN BASE A PAGOS PENDIENTES",
                                style = BrexaTypography.labelSmall.copy(
                                    color = AccentLime,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Gastos Fijos (${budgetInfo.fixedExpensesCount}):",
                                    style = BrexaTypography.bodySmall.copy(color = TextSecondary, fontSize = 13.sp)
                                )
                                Text(
                                    text = "$baseSymbol ${formatter.format(budgetInfo.fixedExpensesTotalUsd)} $baseCode",
                                    style = BrexaTypography.bodySmall.copy(color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Gastos Variables de este mes (${budgetInfo.variableExpensesCount}):",
                                    style = BrexaTypography.bodySmall.copy(color = TextSecondary, fontSize = 13.sp)
                                )
                                Text(
                                    text = "$baseSymbol ${formatter.format(budgetInfo.variableExpensesTotalUsd)} $baseCode",
                                    style = BrexaTypography.bodySmall.copy(color = AccentLime, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(BorderSolid)
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "TOTAL PRESUPUESTO AUTO:",
                                    style = BrexaTypography.labelSmall.copy(color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                )
                                Text(
                                    text = "$baseSymbol ${formatter.format(budgetInfo.fixedExpensesTotalUsd + budgetInfo.variableExpensesTotalUsd)} $baseCode",
                                    style = BrexaTypography.titleMedium.copy(color = AccentLime, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                )
                            }

                            Text(
                                text = "💡 Se recalcula en vivo si agregas, editas o cambias compromisos fijos o variables para ${budgetInfo.monthName}.",
                                style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp)
                            )
                        }
                    } else {
                        // Entrada Manual
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BrutalistTextField(
                                value = manualInput,
                                onValueChange = { input ->
                                    if (input.isEmpty() || input.matches(Regex("^\\d*(\\.\\d{0,2})?$"))) {
                                        manualInput = input
                                    }
                                },
                                label = "MONTO TOTAL DEL PRESUPUESTO ($baseCode)",
                                placeholder = "ej. 350.00",
                                prefix = "$baseSymbol ",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )

                            Text(
                                text = "Escribe el tope de gasto mensual que deseas cumplir. Útil si deseas presupuestar salidas, ocio y compras espontáneas.",
                                style = BrexaTypography.labelSmall.copy(color = TextMuted, fontSize = 12.sp, lineHeight = 14.sp)
                            )
                        }
                    }

                    // Resumen de gasto actual este mes
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(SurfaceCardElevated, RectangleShape)
                            .border(1.dp, BorderSolid, RectangleShape)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Gasto real a la fecha:",
                            style = BrexaTypography.labelSmall.copy(color = TextSecondary, fontSize = 13.sp)
                        )
                        Text(
                            text = "$baseSymbol ${formatter.format(budgetInfo.spentThisMonthUsd)} $baseCode",
                            style = BrexaTypography.labelSmall.copy(
                                color = if (budgetInfo.isOverBudget) ExpenseRed else AccentLime,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        )
                    }
                }
            },
            confirmButton = {
                BrutalistButton(
                    text = "GUARDAR PRESUPUESTO",
                    onClick = {
                        val amount = if (selectedMode == "MANUAL") {
                            manualInput.toDoubleOrNull() ?: 0.0
                        } else {
                            budgetInfo.fixedExpensesTotalUsd + budgetInfo.variableExpensesTotalUsd
                        }
                        viewModel.setBudgetConfig(selectedMode, amount)
                        Toast.makeText(context, "Presupuesto de ${budgetInfo.monthName} actualizado", Toast.LENGTH_SHORT).show()
                        showBudgetModal = false
                    },
                    containerColor = AccentLime,
                    contentColor = TextOnLime,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }

    // --- TOUR GUIADO INTERACTIVO NEOBRUTALISTA ---
    val activeTargetRect = when (tourStepIndex) {
        0 -> totalCardRect
        1 -> quickActionsRect
        2 -> accountsHeaderRect
        else -> null
    }

    if (showTour) {
        OnboardingTour(
            currentStepIndex = tourStepIndex,
            targetRect = activeTargetRect,
            onStepChange = { nextIndex ->
                tourStepIndex = nextIndex
            },
            onFinishTour = {
                prefs.edit().putBoolean("has_seen_onboarding_tour", true).apply()
                showTour = false
                onTourDismissed()
            }
        )
    }
}
}
