package com.alsalama.custody

import kotlin.math.sin

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.ListenerRegistration
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import kotlinx.coroutines.delay

private val SalamaGreen = Color(0xFF176B55)
private val SalamaDark = Color(0xFF153F35)
private val PageBackground = Color(0xFFF2F6F4)
private val MutedText = Color(0xFF718079)

private data class NotificationTarget(val eventType: String, val documentId: String, val employeeName: String)

private data class LoginAccount(
    val code: String,
    val displayName: String,
    val roleTitle: String,
    val sections: List<String>
)

// رمز الدخول يحدد واجهة الموظف فقط.
private val loginAccounts = listOf(
    LoginAccount("", "عمرو سامي", "مدير التطبيق", listOf(
        "جميع العهد والمصروفات", "مصروفات تحتاج مراجعة", "البحث عن المصروفات"
    )),
    LoginAccount("", "سامي هنداوي", "الإدارة المالية", listOf(
        "لوحة متابعة العهد الأربعة", "تمويل العهد",
        "الإجماليات والأرصدة والتقارير"
    )),
    LoginAccount("", "عبدالله", "مسؤول العمليات", listOf(
        "جميع العهد والمصروفات", "مصروفات تحتاج مراجعة", "البحث عن المصروفات"
    )),
    LoginAccount("", "أحمد حمدي", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    // محمد السيد: درجة ثانية، بنفس صلاحيات أحمد حمدي تمامًا.
    LoginAccount("", "محمد السيد", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    // حسابات الدرجة الثانية: بيانات مالية شخصية فقط، بلا إدارة أو تمويل.
    LoginAccount("", "أحمد حسن", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    LoginAccount("", "أحمد ياسر", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    LoginAccount("", "User1", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    LoginAccount("", "User2", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    LoginAccount("", "User3", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    )),
    LoginAccount("", "User4", "موظف", listOf(
        "تسجيل مصروفاته الشخصية", "الاطلاع على بياناته المالية فقط"
    ))
)

private fun findAccountByName(employeeName: String, code: String): LoginAccount? =
    loginAccounts.firstOrNull { it.displayName == employeeName }?.copy(code = code)

private fun findAccountByCode(code: String): LoginAccount? =
    loginAccounts.firstOrNull { it.code == code }

class MainActivity : ComponentActivity() {
    private var showResumeSplash by mutableStateOf(false)
    private var firebaseReady by mutableStateOf(false)
    private var firebaseAuthError by mutableStateOf<String?>(null)
    private var pendingNotificationTarget by mutableStateOf<NotificationTarget?>(null)

    override fun onStart() {
        super.onStart()
        // Persist the date before showing: only the first foreground opening of each day qualifies.
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val preferences = getSharedPreferences("alsalama_daily_intro", MODE_PRIVATE)
        val lastIntroDate = preferences.getString("last_intro_date", null)
        if (lastIntroDate != today) {
            preferences.edit().putString("last_intro_date", today).apply()
            showResumeSplash = true
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingNotificationTarget = notificationTargetFromIntent(intent)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 731)
        }
        // Configure Firestore persistence before any component obtains the Firestore instance.
        FirebaseFirestore.getInstance().firestoreSettings =
            FirebaseFirestoreSettings.Builder()
                .setPersistenceEnabled(true)
                .build()
        SalamaPush.registerCurrentDevice()
        // A previously authenticated Firebase user remains available offline.
        // First-time employee-code verification still requires internet.
        ensureFirebaseSession()
        setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (!firebaseReady) {
                        FirebaseAccessGate(error = firebaseAuthError, onRetry = { ensureFirebaseSession() })
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LoginScreen(
                                notificationTarget = pendingNotificationTarget,
                                onNotificationHandled = { pendingNotificationTarget = null }
                            )
                            if (showResumeSplash) ResumeSplashOverlay(onFinished = { showResumeSplash = false })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingNotificationTarget = notificationTargetFromIntent(intent)
    }

    private fun notificationTargetFromIntent(intent: Intent?): NotificationTarget? {
        // App-created notifications use the salama_* keys. Android-displayed FCM
        // notifications return the original data payload keys when tapped.
        val eventType = intent?.getStringExtra("salama_event_type")
            ?: intent?.getStringExtra("eventType")
            ?: return null
        val documentId = intent?.getStringExtra("salama_document_id")
            ?: intent?.getStringExtra("documentId").orEmpty()
        val employeeName = intent?.getStringExtra("salama_employee_name")
            ?: intent?.getStringExtra("employeeName").orEmpty()
        if (eventType !in setOf("expense", "funding", "settlement") ||
            documentId.isBlank() || employeeName.isBlank()) return null
        return NotificationTarget(eventType, documentId, employeeName)
    }

    private fun ensureFirebaseSession() {
        val auth = FirebaseAuth.getInstance()
        // Never create anonymous sessions. Employees authenticate through the Cloudflare
        // code verifier and Firebase Custom Token after submitting their employee code.
        if (auth.currentUser?.isAnonymous == true) auth.signOut()
        firebaseReady = true
        firebaseAuthError = null
    }
}

@Composable
private fun FirebaseAccessGate(error: String?, onRetry: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
            Text(if (error == null) "جارٍ تأمين الاتصال..." else "تعذر الاتصال الآمن بقاعدة البيانات", color = SalamaDark, fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (error != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(error, color = MutedText, textAlign = TextAlign.Center)
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = onRetry, colors = ButtonDefaults.buttonColors(containerColor = SalamaGreen)) { Text("إعادة المحاولة") }
            }
        }
    }
}

@Composable
private fun ResumeSplashOverlay(onFinished: () -> Unit) {
    val context = LocalContext.current

    // Keep the original artwork untouched; only animate its opacity.
    DisposableEffect(context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val canPlay = audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL &&
            audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) > 0
        if (canPlay) playSalamaIntroSound()
        onDispose { }
    }

    val imageAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        imageAlpha.animateTo(
            1f,
            animationSpec = tween(
                durationMillis = 650,
                easing = androidx.compose.animation.core.FastOutSlowInEasing
            )
        )
        // Let the complete original artwork remain clearly visible.
        delay(2_300)
        imageAlpha.animateTo(
            0f,
            animationSpec = tween(
                durationMillis = 600,
                easing = androidx.compose.animation.core.FastOutLinearInEasing
            )
        )
        onFinished()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF071D17)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.alsalama_resume_splash_2x),
            contentDescription = "مصنع السلامة - م/ سامي هنداوي",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // No zoom, crop, translation, or color changes: the source image stays intact.
                    alpha = imageAlpha.value
                }
        )
    }
}

@Composable
private fun SignedInScreen(
    account: LoginAccount,
    notificationTarget: NotificationTarget? = null,
    onNotificationHandled: () -> Unit = {},
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    // Retain each destination's saveable UI state (including scroll offsets) while another screen is open.
    val screenStateHolder = rememberSaveableStateHolder()
    var openedSection by remember(account.code) { mutableStateOf<String?>(null) }
    var professionalMode by remember(account.code) { mutableStateOf(false) }
    var selectedPerson by remember(account.code) { mutableStateOf<String?>(null) }
    var showSettlement by remember(account.code) { mutableStateOf(false) }
    var showFunding by remember(account.code) { mutableStateOf(false) }
    var showFinancialActions by remember(account.code) { mutableStateOf(false) }
    var showStatistics by remember(account.code) { mutableStateOf(false) }
    var showNotifications by remember(account.code) { mutableStateOf(false) }
    var showWorkerAdvances by remember(account.code) { mutableStateOf(false) }
    var showQuickAdvance by remember(account.code) { mutableStateOf(false) }
    var returnToFinancialActions by remember(account.code) { mutableStateOf(false) }
    var returnToAdminTools by remember(account.code) { mutableStateOf(false) }

    val isFinance = account.displayName == "سامي هنداوي"
    val isAdminManager = account.displayName in setOf("عمرو سامي", "عمرو", "عبدالله", "عبدالله ممدوح")
    // Every employee except Sami, Amr, and Abdullah uses the simple expense-entry / personal-finance flow.
    val isRegularEmployee = !isFinance && !isAdminManager
    var highlightedExpenseId by remember(account.code) { mutableStateOf<String?>(null) }

    LaunchedEffect(account.code, notificationTarget?.eventType, notificationTarget?.documentId) {
        notificationTarget?.let { target ->
            val isExpenseNotification = target.eventType == "expense"
            val targetPerson = if (isExpenseNotification) {
                canonicalExpensePersonName(target.employeeName)
            } else {
                target.employeeName
            }

            if (isExpenseNotification) {
                // The first route to display this expense (notification OR expense page) owns its
                // one-time animation. Reopening an already-seen notification must not replay it.
                val seenPrefs = context.getSharedPreferences(
                    "seen_expenses_$targetPerson", Context.MODE_PRIVATE
                )
                val seenIds = seenPrefs.getStringSet("seen_ids", emptySet())?.toMutableSet()
                    ?: mutableSetOf()
                val wasAlreadySeen = target.documentId in seenIds
                highlightedExpenseId = if (wasAlreadySeen) null else target.documentId
                seenIds.add(target.documentId)
                seenPrefs.edit().putStringSet("seen_ids", seenIds).apply()
                context.getSharedPreferences("alsalama_finance_unread", Context.MODE_PRIVATE)
                    .edit()
                    .putLong("last_read_$targetPerson", System.currentTimeMillis())
                    .apply()
            } else {
                // Funding and settlement records belong to the employee's financial statement.
                // Open that employee directly; do not show the expense highlight animation.
                highlightedExpenseId = null
            }

            selectedPerson = targetPerson
            if (isAdminManager) professionalMode = true

            // A notification tap must take priority over whichever screen was already open,
            // including worker advances and the quick-advance dialog.
            openedSection = null
            showSettlement = false
            showFunding = false
            showFinancialActions = false
            showStatistics = false
            showNotifications = false
            showWorkerAdvances = false
            showQuickAdvance = false
            returnToFinancialActions = false
            returnToAdminTools = false
            onNotificationHandled()
        }
    }

    // Reading an employee's custody statement marks that employee's pending push alerts as read.
    // Android launcher badges are based on active notifications, so cancelling them updates the icon count.
    LaunchedEffect(account.code, selectedPerson) {
        selectedPerson?.let { person ->
            SalamaPush.clearNotificationsForEmployee(context, person)
        }
    }

    // Android system Back navigates through the in-app screens.
    androidx.activity.compose.BackHandler(
        enabled = openedSection != null || selectedPerson != null || showSettlement || showFunding || showFinancialActions || showStatistics || showNotifications || showWorkerAdvances || showQuickAdvance || professionalMode
    ) {
        when {
            showQuickAdvance -> showQuickAdvance = false
            showWorkerAdvances -> { showWorkerAdvances = false; if (returnToFinancialActions) showFinancialActions = true }
            showSettlement -> showSettlement = false
            showStatistics -> { showStatistics = false; if (returnToFinancialActions) showFinancialActions = true }
            showNotifications -> {
                showNotifications = false
                if (returnToAdminTools) { openedSection = "التقارير والإعدادات"; returnToAdminTools = false }
                else if (returnToFinancialActions) showFinancialActions = true
            }
            showFunding -> { showFunding = false; if (returnToFinancialActions) showFinancialActions = true }
            openedSection != null && returnToAdminTools -> { openedSection = "التقارير والإعدادات"; returnToAdminTools = false }
            openedSection != null && returnToFinancialActions -> { openedSection = null; showFinancialActions = true }
            showFinancialActions -> { showFinancialActions = false; returnToFinancialActions = false }
            selectedPerson != null -> {
                selectedPerson = null
                // Clear the notification target on both toolbar Back and Android system Back.
                highlightedExpenseId = null
            }
            openedSection != null -> openedSection = null
            professionalMode -> professionalMode = false
        }
    }

    if (showQuickAdvance) {
        screenStateHolder.SaveableStateProvider("screen:${account.code}:WorkerAdvanceEntryScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            WorkerAdvanceEntryScreen(custodyHolder = account.displayName, createdBy = account.displayName, onBack = { showQuickAdvance = false }, onSaved = { showQuickAdvance = false })
            }
        return
    }
    if (showWorkerAdvances) {
        screenStateHolder.SaveableStateProvider("screen:${account.code}:WorkerAdvancesManagementScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            WorkerAdvancesManagementScreen(
            createdBy = account.displayName,
            onBack = { showWorkerAdvances = false; if (returnToFinancialActions) showFinancialActions = true },
            canClear = isFinance
        )
            }
        return
    }
    if (showSettlement) {
        screenStateHolder.SaveableStateProvider("screen:${account.code}:CustodySettlementScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            CustodySettlementScreen(employee = selectedPerson.orEmpty(), createdBy = account.displayName, onBack = { showSettlement = false })
            }
        return
    }

    if (showNotifications) {
        val allowed = if (account.displayName == "أحمد حمدي") listOf(account.displayName) else null
        screenStateHolder.SaveableStateProvider("screen:${account.code}:ActivityNotificationsScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ActivityNotificationsScreen(allowed) {
            showNotifications = false
            if (returnToAdminTools) { openedSection = "التقارير والإعدادات"; returnToAdminTools = false }
            else if (returnToFinancialActions) showFinancialActions = true
        }
            }
        return
    }

    if (openedSection != null) {
        when (openedSection) {
            "جميع العهد والمصروفات", "الاطلاع على جميع العهد والمصروفات" ->
                if (isAdminManager) {
                    if (selectedPerson != null) {
                        screenStateHolder.SaveableStateProvider("screen:${account.code}:PersonExpensesScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            PersonExpensesScreen(
                            person = selectedPerson.orEmpty(),
                            onSettle = { },
                            onBack = { selectedPerson = null },
                            onSignOut = onSignOut,
                            canSettle = false
                        )
            }
                    } else {
                        screenStateHolder.SaveableStateProvider("screen:${account.code}:FinanceDashboardScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            FinanceDashboardScreen(
                            onOpenPerson = { person -> selectedPerson = person },
                            onOpenFinancialActions = {},
                            onOpenWorkerAdvances = { returnToFinancialActions = false; showWorkerAdvances = true },
                            onSignOut = onSignOut,
                            headerName = account.displayName,
                        )
            }
                    }
                } else {
                    screenStateHolder.SaveableStateProvider("screen:${account.code}:ManagedExpensesScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ManagedExpensesScreen(
                        title = openedSection.orEmpty(),
                        allowedEmployees = null,
                        reviewOnly = false,
                        onBack = { openedSection = null }
                    )
            }
                }
            "البحث عن المصروفات" ->
                screenStateHolder.SaveableStateProvider("screen:${account.code}:ManagedExpensesScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ManagedExpensesScreen(
                    title = "البحث عن المصروفات",
                    allowedEmployees = null,
                    reviewOnly = false,
                    onBack = { openedSection = null }
                )
            }
            "مصروفات تحتاج مراجعة", "مراجعة المصروفات غير المصنفة" ->
                if (account.displayName in setOf("عمرو سامي", "عمرو", "عبدالله", "عبدالله ممدوح")) {
                    screenStateHolder.SaveableStateProvider("screen:${account.code}:ManagedExpensesScreen:3:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ManagedExpensesScreen(
                        title = openedSection.orEmpty(),
                        allowedEmployees = null,
                        reviewOnly = true,
                        onBack = {
                            if (returnToAdminTools) { openedSection = "التقارير والإعدادات"; returnToAdminTools = false }
                            else { openedSection = null; if (returnToFinancialActions) showFinancialActions = true }
                        },
                        canReview = true
                    )
            }
                } else {
                    screenStateHolder.SaveableStateProvider("screen:${account.code}:RoleAndAppInfoScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            RoleAndAppInfoScreen(account.displayName, account.roleTitle) { openedSection = null }
            }
                }
            "السجل" ->
                screenStateHolder.SaveableStateProvider("screen:${account.code}:ManagedExpensesScreen:4:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ManagedExpensesScreen(
                    title = "سجل المصروفات",
                    allowedEmployees = null,
                    reviewOnly = false,
                    onBack = { openedSection = null; if (returnToFinancialActions) showFinancialActions = true },
                    historyMode = true
                )
            }
            "التقارير والإعدادات", "التقارير", "معلومات التطبيق", "إدارة المستخدمين والصلاحيات" ->
                screenStateHolder.SaveableStateProvider("screen:${account.code}:RoleAndAppInfoScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            RoleAndAppInfoScreen(account.displayName, account.roleTitle) { openedSection = null }
            }
            "الاطلاع على بياناته المالية فقط" ->
                screenStateHolder.SaveableStateProvider("screen:${account.code}:PersonExpensesScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            PersonExpensesScreen(
                    person = account.displayName,
                    onSettle = {},
                    onBack = { openedSection = null },
                    onSignOut = onSignOut,
                    canSettle = false
                )
            }
            "تسجيل مصروفاته الشخصية", "تسجيل مصروفاته الشخصية" ->
                screenStateHolder.SaveableStateProvider("screen:${account.code}:ExpenseQuickEntryScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ExpenseQuickEntryScreen(
                    account = account,
                    onProfessional = { openedSection = null },
                    onSignOut = onSignOut,
                    allowBeneficiarySelection = false,
                    onQuickAdvance = { showQuickAdvance = true }
                )
            }
            else -> screenStateHolder.SaveableStateProvider("screen:${account.code}:RoleAndAppInfoScreen:3:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            RoleAndAppInfoScreen(account.displayName, account.roleTitle) { openedSection = null }
            }
        }
        return
    }

    if (isAdminManager && showStatistics) {
        screenStateHolder.SaveableStateProvider("screen:${account.code}:ExpenseStatisticsScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ExpenseStatisticsScreen(onBack = { showStatistics = false }, allowEditExpenseCategories = true)
            }
        return
    }

    if (isFinance) {
        if (showStatistics) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:ExpenseStatisticsScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ExpenseStatisticsScreen(onBack = { showStatistics = false; if (returnToFinancialActions) showFinancialActions = true })
            }
            return
        }
        if (showFinancialActions) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:FinancialActionsScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            FinancialActionsScreen(
                onFundCustody = { returnToFinancialActions = true; showFinancialActions = false; showFunding = true },
                onOpenStatistics = { returnToFinancialActions = true; showFinancialActions = false; showStatistics = true },
                onOpenNotifications = { returnToFinancialActions = true; showFinancialActions = false; showNotifications = true },
                onOpenReview = { returnToFinancialActions = true; showFinancialActions = false; openedSection = "مراجعة المصروفات غير المصنفة" },
                onOpenAllExpenses = { returnToFinancialActions = true; showFinancialActions = false; openedSection = "السجل" },
                onOpenWorkerAdvances = { returnToFinancialActions = true; showFinancialActions = false; showWorkerAdvances = true },
                onBack = { showFinancialActions = false; returnToFinancialActions = false },
                onSignOut = onSignOut
            )
            }
            return
        }
        if (showFunding) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:FundingEntryScreen:1:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            FundingEntryScreen(
                createdBy = account.displayName,
                onBack = { showFunding = false; if (returnToFinancialActions) showFinancialActions = true }
            )
            }
            return
        }
        if (selectedPerson != null) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:PersonExpensesScreen:3:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            PersonExpensesScreen(
                person = selectedPerson.orEmpty(),
                onSettle = { showSettlement = true },
                onBack = { selectedPerson = null; highlightedExpenseId = null },
                onSignOut = onSignOut,
                highlightExpenseId = highlightedExpenseId
            )
            }
            return
        }
        screenStateHolder.SaveableStateProvider("screen:${account.code}:FinanceDashboardScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            FinanceDashboardScreen(
            onOpenPerson = { person ->
                selectedPerson = person
            },
            onOpenFinancialActions = { showFinancialActions = true },
            onOpenWorkerAdvances = { returnToFinancialActions = false; showWorkerAdvances = true },
            onSignOut = onSignOut
        )
            }
        return
    }

    // Amr and Abdullah must retain the same simple landing screen as regular employees.
    // Their quick worker-advance action and professional-mode entry are part of this home screen.
    if (isRegularEmployee || isAdminManager) {
        if (selectedPerson != null) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:PersonExpensesScreen:4:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            PersonExpensesScreen(
                person = selectedPerson.orEmpty(),
                onSettle = {},
                onBack = { selectedPerson = null; professionalMode = false; highlightedExpenseId = null },
                onSignOut = onSignOut,
                canSettle = false,
                highlightExpenseId = highlightedExpenseId
            )
            }
        } else if (!professionalMode) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:ExpenseQuickEntryScreen:2:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            ExpenseQuickEntryScreen(
                account = account,
                onProfessional = { professionalMode = true },
                allowBeneficiarySelection = false,
                onSignOut = onSignOut,
                onQuickAdvance = { showQuickAdvance = true }
            )
            }
        } else if (isAdminManager) {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:FinanceDashboardScreen:3:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            FinanceDashboardScreen(
                showManagerTools = true,
                onOpenPerson = { person -> selectedPerson = person },
                onOpenFinancialActions = {},
                onOpenWorkerAdvances = { returnToFinancialActions = false; showWorkerAdvances = true },
                onOpenStatistics = { showStatistics = true },
                onOpenReview = { openedSection = "مصروفات تحتاج مراجعة" },
                onSignOut = onSignOut,
                headerName = account.displayName
            )
            }
        } else {
            screenStateHolder.SaveableStateProvider("screen:${account.code}:PersonExpensesScreen:5:${openedSection.orEmpty()}:${selectedPerson.orEmpty()}") {
            PersonExpensesScreen(
                person = account.displayName,
                onSettle = {},
                onBack = { professionalMode = false },
                onSignOut = onSignOut,
                canSettle = false,
                highlightExpenseId = highlightedExpenseId
            )
            }
        }
        return
    }

    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopBar(onSignOut)
            Spacer(modifier = Modifier.height(24.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SalamaDark)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("أهلاً بيك يا ${account.displayName}", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(account.roleTitle, color = Color(0xFFD1E8DC), fontSize = 15.sp)
                    }
                    FactoryLogoMark()
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            Text("الوضع الاحترافي", modifier = Modifier.fillMaxWidth(), color = SalamaDark, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(14.dp))
            account.sections.forEachIndexed { index, section ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 11.dp).clickable { openedSection = section },
                    shape = RoundedCornerShape(17.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${index + 1}", color = SalamaGreen, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(section, modifier = Modifier.weight(1f).padding(horizontal = 15.dp), color = SalamaDark, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text("‹", color = SalamaGreen, fontSize = 26.sp)
                    }
                }
            }
            if (!isAdminManager) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { showNotifications = true },
                    shape = RoundedCornerShape(15.dp), colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🔔", fontSize = 21.sp)
                        Text("سجل الإشعارات والحركات", modifier = Modifier.weight(1f).padding(horizontal = 12.dp), color = SalamaDark, fontWeight = FontWeight.Bold)
                        Text("‹", color = SalamaGreen, fontSize = 24.sp)
                    }
                }
            }
            if (isRegularEmployee) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { professionalMode = false },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SalamaGreen)
                ) { Text("العودة لتسجيل المصروف", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun TopBar(onSignOut: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onSignOut) {
            Text("تغيير الحساب", color = SalamaGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

internal fun playSalamaSuccessSound() {
    // Original in-app success chime: three soft, bright notes.
    // It is synthesized locally and does not use the phone's notification sounds.
    val sampleRate = 44_100
    val durationMs = 620
    val sampleCount = sampleRate * durationMs / 1_000
    val samples = ShortArray(sampleCount)
    val notes = listOf(
        Triple(659.25, 0.00, 0.22),
        Triple(783.99, 0.16, 0.24),
        Triple(987.77, 0.34, 0.28)
    )

    for (i in samples.indices) {
        val time = i.toDouble() / sampleRate
        var value = 0.0
        for ((frequency, start, length) in notes) {
            val localTime = time - start
            if (localTime >= 0.0 && localTime < length) {
                val attack = (localTime / 0.018).coerceIn(0.0, 1.0)
                val release = ((length - localTime) / 0.075).coerceIn(0.0, 1.0)
                val envelope = minOf(attack, release)
                val fundamental = kotlin.math.sin(2.0 * Math.PI * frequency * localTime)
                val shimmer = 0.22 * kotlin.math.sin(2.0 * Math.PI * frequency * 2.01 * localTime)
                value += (fundamental + shimmer) * envelope * 0.24
            }
        }
        samples[i] = (value.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
    }

    val audioFormat = AudioFormat.Builder()
        .setSampleRate(sampleRate)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .build()
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    val track = AudioTrack.Builder()
        .setAudioAttributes(audioAttributes)
        .setAudioFormat(audioFormat)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(samples.size * 2)
        .build()

    try {
        track.write(samples, 0, samples.size)
        track.play()
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            } catch (_: IllegalStateException) {
            } finally {
                track.release()
            }
        }, durationMs.toLong() + 180L)
    } catch (_: Exception) {
        track.release()
    }
}

private fun playSalamaIntroSound() {
    // One clean, modern tonal chime: a soft attack, a single sustained pitch,
    // and a smooth release. Generated locally; no external audio asset needed.
    val sampleRate = 44_100
    val durationMs = 1_250
    val totalSamples = sampleRate * durationMs / 1_000
    val samples = ShortArray(totalSamples)
    val frequency = 660.0 // E5: warm, clear, and unobtrusive

    for (i in samples.indices) {
        val time = i.toDouble() / sampleRate
        val attack = (time / 0.055).coerceIn(0.0, 1.0)
        val release = ((durationMs / 1_000.0 - time) / 0.32).coerceIn(0.0, 1.0)
        val envelope = attack * release
        val fundamental = sin(2.0 * Math.PI * frequency * time)
        val subtleOvertone = sin(2.0 * Math.PI * frequency * 2.0 * time) * 0.08
        val value = (fundamental + subtleOvertone) * envelope * 0.22
        samples[i] = (value.coerceIn(-0.85, 0.85) * Short.MAX_VALUE).toInt().toShort()
    }

    val audioTrack = AudioTrack(
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build(),
        AudioFormat.Builder()
            .setSampleRate(sampleRate)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build(),
        samples.size * 2,
        AudioTrack.MODE_STATIC,
        AudioManager.AUDIO_SESSION_ID_GENERATE
    )

    audioTrack.write(samples, 0, samples.size)
    audioTrack.setNotificationMarkerPosition(samples.size)
    audioTrack.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
        override fun onMarkerReached(track: AudioTrack) {
            track.release()
        }

        override fun onPeriodicNotification(track: AudioTrack) = Unit
    })
    audioTrack.play()
}

@Composable
private fun ExpenseQuickEntryScreen(
    account: LoginAccount,
    onProfessional: () -> Unit,
    onSignOut: () -> Unit,
    allowBeneficiarySelection: Boolean = false,
    onQuickAdvance: () -> Unit = {}
) {
    var amount by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var selectedBeneficiary by remember(account.code) { mutableStateOf(account.displayName) }
    var isSaving by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var lastSuccessMessage by remember { mutableStateOf<String?>(null) }
    var isPendingSync by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    var feedbackAnimationKey by remember { mutableStateOf(0) }
    var learnedExpenseExamples by remember { mutableStateOf<List<ExpenseLearningExample>>(emptyList()) }
    val feedbackScale = remember { Animatable(0.72f) }

    // Only manager-approved corrections are reused as examples; original expenses stay untouched.
    LaunchedEffect(Unit) {
        FirebaseFirestore.getInstance().collection("expenses")
            .whereEqualTo("reviewStatus", "reviewed")
            .get()
            .addOnSuccessListener { snapshot ->
                learnedExpenseExamples = snapshot.documents.mapNotNull { document ->
                    val description = document.getString("description").orEmpty()
                    val category = document.getString("category").orEmpty()
                    if (description.isNotBlank() && category.isNotBlank()) {
                        ExpenseLearningExample(description, category)
                    } else null
                }
            }
    }
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(saveMessage) {
        if (saveMessage != null) {
            delay(10_000L)
            saveMessage = null
        }
    }
    LaunchedEffect(feedbackAnimationKey) {
        if (feedbackAnimationKey > 0) {
            feedbackScale.snapTo(0.72f)
            feedbackScale.animateTo(1.12f, tween(220))
            feedbackScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
    }
    val amountValue = amount.trim().replace(',', '.').toDoubleOrNull()
    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
            TopBar(onSignOut)
            Spacer(modifier = Modifier.height(30.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                Text("تسجيل مصروف", color = SalamaDark, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                if (account.displayName == "عمرو سامي" || account.displayName == "عبدالله") {
                    TextButton(onClick = onQuickAdvance) {
                        Text("♙  سلفة عامل", color = SalamaGreen, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text("حساب ${account.displayName}", color = MutedText, fontSize = 16.sp)
            Spacer(modifier = Modifier.height(28.dp))
            if (allowBeneficiarySelection) {
                Text("المصروف يخص", color = SalamaDark, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    listOf(account.displayName, "أحمد حسن").forEach { name ->
                        Card(Modifier.weight(1f).clickable { selectedBeneficiary = name },
                            colors = CardDefaults.cardColors(containerColor = if (selectedBeneficiary == name) Color(0xFFE2F1E8) else Color.White),
                            shape = RoundedCornerShape(12.dp)) {
                            Text(name, modifier = Modifier.fillMaxWidth().padding(12.dp), color = SalamaDark, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            OutlinedTextField(
                value = details, onValueChange = { details = it },
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) saveMessage = null }, minLines = 2,
                label = { Text("بيان المصروف") }, placeholder = { Text("اكتب المصروف باختصار") },
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = amount, onValueChange = { amount = it },
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) saveMessage = null }, singleLine = true,
                label = { Text("المبلغ بالجنيه") }, placeholder = { Text("0.00") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(16.dp)
            )
            Spacer(modifier = Modifier.height(22.dp))
            Button(
                onClick = {
                    keyboardController?.hide()
                    val cleanDetails = details.trim()
                    val cleanAmount = amountValue
                    if (cleanDetails.isNotEmpty() && cleanAmount != null && cleanAmount > 0.0) {
                        isSaving = true
                        val offlineMessages = listOf(
                            "تمام، المصروف اتحفظ على جهازك وهيتبعت أول ما النت يرجع ☁️",
                            "ولا يهمك.. حفظناه عندك، وأول ما النت يرجع هيتبعت تلقائيًا 📲",
                            "المصروف في الأمان على جهازك.. والمزامنة أول ما الاتصال يرجع 🔄",
                            "كله تمام! المصروف اتحفظ محليًا ومستني الإنترنت 🌥️"
                        )
                        saveMessage = offlineMessages.random()
                        isPendingSync = true
                        saveFailed = false
                        feedbackAnimationKey += 1
                        playSalamaSuccessSound()
                        val classification = classifyExpense(cleanDetails, learnedExpenseExamples)
                        val expense = hashMapOf<String, Any>(
                            "description" to cleanDetails,
                            "amount" to cleanAmount,
                            "currency" to "EGP",
                            "employeeName" to selectedBeneficiary,
                            "employeeCode" to account.code,
                            "recordedBy" to account.displayName,
                            "createdBy" to account.displayName,
                            "category" to classification.category,
                            "needsManagerReview" to classification.needsManagerReview,
                            "reviewStatus" to if (classification.needsManagerReview) "pending" else "not_required",
                            "createdAt" to FieldValue.serverTimestamp(),
                            "createdAtLocal" to Date(),
                            "status" to "active"
                        )
                        // A client-generated ID makes retries idempotent: the same expense
                        // is written to the same document instead of creating duplicates.
                        val expenseId = UUID.randomUUID().toString()
                        // Keep expense registration on the existing Firestore collection.
                        // FinanceDashboard counts this as a legacy expense when no ledger link exists.
                        FirebaseFirestore.getInstance()
                            .collection("expenses")
                            .document(expenseId)
                            .set(expense)
                            .addOnSuccessListener {
                                SalamaPush.notifyEvent("expense", expenseId)
                                isPendingSync = false
                                saveFailed = false
                                val successMessages = listOf(
                                    "عاش يا بطل! المصروف اتسجل بنجاح 👏",
                                    "تمام كده.. شغل مظبوط ✅",
                                    "تسلم إيدك.. العملية تمت بنجاح 🌟",
                                    "واحدة كمان في السليم! 😎",
                                    "كده تمام يا معلم.. المصروف اتسجل ❤️",
                                    "برافو عليك! كل حاجة تمام 💪",
                                    "المصروف اتسجل.. يومك إنجازات 🎯",
                                    "فل الفل! العملية تمت بنجاح ✨"
                                )
                                val availableMessages = successMessages.filterNot { it == lastSuccessMessage }
                                saveMessage = availableMessages.random()
                                lastSuccessMessage = saveMessage
                                feedbackAnimationKey += 1
                            }
                            .addOnFailureListener { error ->
                                isPendingSync = false
                                saveFailed = true
                                saveMessage = "مقدرناش نأكد تسجيل المصروف. راجع الاتصال وحاول تاني."
                            }
                        // Firestore persists this write locally and queues it while offline.
                        // Do not keep the form locked while waiting for the server acknowledgement.
                        isSaving = false
                        details = ""
                        amount = ""
                    }
                },
                enabled = !isSaving && details.isNotBlank() && amountValue != null && amountValue > 0.0,
                modifier = Modifier.fillMaxWidth().height(60.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SalamaGreen)
            ) {
                Text(
                    if (isSaving) "جارٍ تسجيل المصروف..." else "تسجيل المصروف",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            AnimatedVisibility(
                visible = saveMessage != null,
                enter = fadeIn() + scaleIn()
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            saveFailed -> Color(0xFFFFEEEE)
                            isPendingSync -> Color(0xFFFFF6E5)
                            else -> Color(0xFFE8F5EE)
                        }
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .scale(feedbackScale.value)
                                .background(
                                    when {
                                        saveFailed -> Color(0xFFF9DADA)
                                        isPendingSync -> Color(0xFFFFE7B5)
                                        else -> Color(0xFFCDEBD8)
                                    },
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when {
                                    saveFailed -> "!"
                                    isPendingSync -> "☁"
                                    else -> "✓"
                                },
                                color = when {
                                    saveFailed -> Color(0xFFB42318)
                                    isPendingSync -> Color(0xFF9A6700)
                                    else -> Color(0xFF176B55)
                                },
                                fontSize = 27.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        Spacer(modifier = Modifier.size(12.dp))
                        Text(
                            text = saveMessage.orEmpty(),
                            modifier = Modifier.weight(1f),
                            color = when {
                                saveFailed -> Color(0xFFB42318)
                                isPendingSync -> Color(0xFF805600)
                                else -> SalamaDark
                            },
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Start
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(44.dp))
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onProfessional() },
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(Color(0xFFE7F1EC), RoundedCornerShape(15.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⚙", color = SalamaGreen, fontSize = 29.sp)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text("الوضع الاحترافي", color = SalamaDark, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(3.dp))
                        Text("باقي الخصائص والإعدادات", color = MutedText, fontSize = 13.sp)
                    }
                    Text("‹", color = SalamaGreen, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

internal fun isWorkerAdvanceExpense(expenseType: String?, category: String?, description: String?): Boolean {
    val normalizedCategory = category.orEmpty().trim()
    val normalizedDescription = description.orEmpty().trim()
    return expenseType == "worker_advance" ||
        normalizedCategory == "سلف عمال" ||
        normalizedDescription.startsWith("سلفة عامل") ||
        normalizedDescription.startsWith("سلف عامل")
}

private data class ExpenseRecord(
    val id: String,
    val description: String,
    val amount: Double,
    val category: String,
    val needsManagerReview: Boolean,
    val createdAt: Date?,
    val pendingSync: Boolean = false,
    val isWorkerAdvance: Boolean = false,
    val advanceWorkerName: String = ""
)

private data class PersonCustodyMovement(
    val type: String,
    val amount: Double,
    val expenseId: String?,
    val settlementDirection: String? = null,
    val date: Date? = null
)

private fun formatExpenseAmount(amount: Double): String =
    java.text.DecimalFormat("#,##0.##", java.text.DecimalFormatSymbols(Locale.US)).format(amount)

private fun formatArabicDateTime(date: Date): String {
    val dateText = SimpleDateFormat("yyyy/MM/dd - hh:mm", Locale.US).format(date)
    val period = if (Calendar.getInstance().apply { time = date }.get(Calendar.HOUR_OF_DAY) < 12) {
        "صباحًا"
    } else {
        "مساءً"
    }
    return dateText + " " + period
}

private fun displayExpenseCategory(category: String): String = when (category) {
    "صيانة ومصنعية" -> "صيانة سيارات"
    "خامات وقطع غيار ومستلزمات تشغيل", "أدوات وسلامة ومستلزمات عامة" -> "مستلزمات ورشة"
    else -> category.ifBlank { "أخرى" }
}

private fun expenseCategoryIcon(category: String): String = when (displayExpenseCategory(category)) {
    "مأكولات ومشروبات" -> "🥪"
    "مواصلات وانتقالات" -> "🚚"
    "وقود" -> "⛽"
    "صيانة سيارات" -> "🚗"
    "مستلزمات ورشة" -> "🛠️"
    "كارتات ورسوم عبور" -> "🛣️"
    "إكراميات" -> "💵"
    else -> "📌"
}

private fun canonicalExpensePersonName(name: String): String =
    when (name) {
        "عمرو" -> "عمرو سامي"
        else -> name
    }

@Composable
private fun ExpenseEntryCard(
    item: ExpenseRecord,
    isNew: Boolean,
    isHistorical: Boolean = false,
    isHighlighted: Boolean = false
) {
    val notificationPulse = remember(item.id) { Animatable(1f) }
    LaunchedEffect(isHighlighted, isNew) {
        if (isHighlighted || isNew) {
            // Keep a gentle pulse running for the first unread view only.
            // Leaving the screen cancels this effect automatically.
            while (true) {
                notificationPulse.animateTo(1.008f, tween(1_050))
                notificationPulse.animateTo(1f, tween(1_050))
            }
        } else {
            notificationPulse.snapTo(1f)
        }
    }
    var showFundingSource by remember(item.id) { mutableStateOf(false) }
    val cardBackground = if (isHistorical) Color(0xFFE1E4E7) else Color.White
    val mainTextColor = if (isHistorical) Color(0xFF303943) else SalamaDark
    val amountColor = if (isHistorical) Color(0xFF3E4853) else SalamaGreen

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { scaleX = notificationPulse.value; scaleY = notificationPulse.value }
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = { showFundingSource = true }
                )
            },
        shape = RoundedCornerShape(17.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isHighlighted || isNew -> Color(0xFFE8EEF3)
                isNew -> Color(0xFFF0F8F2)
                else -> cardBackground
            }
        ),
        border = when {
            isHighlighted || isNew -> BorderStroke(1.dp, Color(0xFFAABBCB))
            isNew -> BorderStroke(1.dp, Color(0xFF9BCBAA))
            else -> null
        },
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHistorical) 0.dp else 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 11.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    item.description,
                    modifier = Modifier.weight(1f),
                    color = mainTextColor,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 27.sp
                )
                if (item.isWorkerAdvance) {
                    Spacer(modifier = Modifier.size(6.dp))
                    Text("سلفة عامل" + if (item.advanceWorkerName.isNotBlank()) " · " + item.advanceWorkerName else "",
                        modifier = Modifier.background(Color(0xFFFFE9C7), RoundedCornerShape(8.dp)).padding(horizontal = 7.dp, vertical = 3.dp),
                        color = Color(0xFF8A570B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (isNew) {
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        "جديد",
                        modifier = Modifier
                            .background(Color(0xFFE8F0F8), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        color = Color(0xFF365C78),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (isHistorical) {
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(
                        "مصروف قديم",
                        modifier = Modifier
                            .background(Color(0xFFCDD2D8), RoundedCornerShape(8.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        color = Color(0xFF35404B),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(5.dp))
            Text(
                formatExpenseAmount(item.amount) + " جنيه",
                color = amountColor,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )

            if (item.pendingSync) {
                Spacer(modifier = Modifier.height(9.dp))
                Text(
                    "بانتظار المزامنة",
                    modifier = Modifier
                        .background(Color(0xFFDCE5F0), RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    color = Color(0xFF294C75),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showFundingSource) {
        AlertDialog(
            onDismissRequest = { showFundingSource = false },
            title = {
                Text(
                    "مصدر التمويل:",
                    color = SalamaDark,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    "سيتم ربط المصروف بالشخص الذي موّل العهدة لاحقًا.",
                    color = MutedText
                )
            },
            confirmButton = {
                TextButton(onClick = { showFundingSource = false }) {
                    Text("تمام", color = SalamaGreen)
                }
            },
            containerColor = Color.White
        )
    }
}

private fun expenseDayStart(date: Date): Date =
    Calendar.getInstance().apply {
        time = date
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.time

private fun isSameExpenseDay(first: Date, second: Date): Boolean =
    expenseDayStart(first) == expenseDayStart(second)

// Finds the nearest earlier date that actually contains expenses; empty calendar days are skipped.
private fun previousAvailableExpenseDay(expenses: List<ExpenseRecord>, before: Date): Date? {
    val beforeDay = expenseDayStart(before)
    return expenses.mapNotNull { it.createdAt?.let(::expenseDayStart) }
        .distinctBy { it.time }
        .filter { it.before(beforeDay) }
        .maxOrNull()
}

@Composable
private fun PersonExpensesScreen(
    person: String,
    onSettle: () -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit,
    canSettle: Boolean = true,
    highlightExpenseId: String? = null
) {
    val context = LocalContext.current
    val canonicalPerson = remember(person) { canonicalExpensePersonName(person) }
    val seenPreferences = remember(canonicalPerson) {
        context.getSharedPreferences("seen_expenses_$canonicalPerson", Context.MODE_PRIVATE)
    }
    var seenExpenseIds by remember(person) {
        mutableStateOf(seenPreferences.getStringSet("seen_ids", emptySet())?.toSet() ?: emptySet())
    }
    var newOnThisVisitExpenseIds by remember(person) { mutableStateOf<Set<String>>(emptySet()) }
    var expenses by remember(person) { mutableStateOf<List<ExpenseRecord>>(emptyList()) }
    var custodyMovements by remember(person) { mutableStateOf<List<PersonCustodyMovement>>(emptyList()) }
    var movementsLoaded by remember(person) { mutableStateOf(false) }
    var loading by remember(person) { mutableStateOf(true) }
    var errorText by remember(person) { mutableStateOf<String?>(null) }
    var closedAt by remember(person) { mutableStateOf<Date?>(null) }
    var showClosedPeriods by remember(person) { mutableStateOf(false) }
    var showNoOpenCustodyDialog by remember(person) { mutableStateOf(false) }

    BackHandler(enabled = showClosedPeriods) { showClosedPeriods = false }

    DisposableEffect(person) {
        val names = if (person == "عمرو") listOf("عمرو سامي", "عمرو") else listOf(person)
        val db = FirebaseFirestore.getInstance()
        val registration: ListenerRegistration = db.collection("expenses")
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                if (error != null) {
                    errorText = error.localizedMessage ?: "تعذر تحميل المصروفات"
                    loading = false
                } else if (snapshot != null) {
                    expenses = snapshot.documents
                        .filter { it.getString("employeeName") in names && it.getString("status") == "active" &&
                            !isWorkerAdvanceExpense(it.getString("expenseType"), it.getString("category"), it.getString("description")) }
                        .map { doc ->
                            ExpenseRecord(
                                id = doc.id,
                                description = doc.getString("description").orEmpty(),
                                amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                                category = doc.getString("category").orEmpty(),
                                needsManagerReview = doc.getBoolean("needsManagerReview") ?: false,
                                createdAt = (doc.getTimestamp("createdAt") ?: doc.getTimestamp("createdAtLocal"))?.toDate(),
                                pendingSync = doc.metadata.hasPendingWrites(),
                                isWorkerAdvance = doc.getString("expenseType") == "worker_advance",
                                advanceWorkerName = doc.getString("advanceWorkerName").orEmpty()
                            )
                        }
                        .sortedByDescending { it.createdAt ?: Date(0) }
                    errorText = null
                    loading = false
                }
            }
        val periodsRegistration = db.collection("custody_periods").addSnapshotListener { snapshot, periodError ->
            if (periodError == null && snapshot != null) {
                closedAt = snapshot.documents.filter { it.getString("employeeName") in names }
                    .mapNotNull { it.getTimestamp("closedAt")?.toDate() ?: (it.get("closedAtLocal") as? Date) }
                    .maxByOrNull { it.time }
            }
        }
        val movementRegistration = db.collection("custody_transactions").addSnapshotListener { snapshot, movementError ->
            if (movementError == null && snapshot != null) {
                custodyMovements = snapshot.documents
                    .filter { it.getString("employeeName") in names && it.getString("status") == "active" }
                    .map { doc ->
                        PersonCustodyMovement(
                            type = doc.getString("type").orEmpty(),
                            amount = (doc.get("amount") as? Number)?.toDouble() ?: 0.0,
                            expenseId = doc.getString("expenseId"),
                            settlementDirection = doc.getString("settlementDirection"),
                            date = (doc.getTimestamp("createdAt") ?: doc.getTimestamp("createdAtLocal"))?.toDate()
                                ?: (doc.get("createdAtLocal") as? Date)
                        )
                    }
                movementsLoaded = true
            }
        }
        onDispose {
            registration.remove()
            movementRegistration.remove()
            periodsRegistration.remove()
        }
    }

    if (showClosedPeriods) {
        ClosedCustodyPeriodsScreen(person) { showClosedPeriods = false }
        return
    }

    val activeExpenses = expenses.filter { closedAt == null || it.createdAt?.after(closedAt!!) == true }
    val activeMovements = custodyMovements.filter { closedAt == null || it.date?.after(closedAt!!) == true }
    val totalFunding = activeMovements.filter { it.type == "funding" }.sumOf { it.amount }
    val totalReturns = activeMovements.filter { it.type == "return" && it.settlementDirection != "factory_pays_employee" }.sumOf { it.amount }
    val totalReimbursements = activeMovements.filter { it.type == "return" && it.settlementDirection == "factory_pays_employee" }.sumOf { it.amount }
    val linkedExpenseIds = activeMovements.filter { it.type == "expense" }.mapNotNull { it.expenseId }.toSet()
    val ledgerExpenses = activeMovements.filter { it.type == "expense" }.sumOf { it.amount }
    val legacyExpenses = activeExpenses.filter { it.id !in linkedExpenseIds }.sumOf { it.amount }
    val totalPersonExpenses = ledgerExpenses + legacyExpenses
    val remainingCustody = totalFunding - totalPersonExpenses - totalReturns + totalReimbursements
    val expenseDays = activeExpenses.filter { it.createdAt != null }
        .groupBy { expenseDayStart(it.createdAt!!).time }
        .toSortedMap(compareByDescending { it })
    val activeExpenseIds = activeExpenses.map { it.id }.toSet()
    LaunchedEffect(activeExpenseIds, custodyMovements) {
        // Keep first-view markers visible for this visit; remember them for the next visit.
        newOnThisVisitExpenseIds = activeExpenseIds - seenExpenseIds
        seenExpenseIds = seenExpenseIds + activeExpenseIds
        // If the statement is already open when fresh custody activity arrives, clear its icon badge too.
        SalamaPush.clearNotificationsForEmployee(context, person)
    }
    LaunchedEffect(seenExpenseIds) {
        seenPreferences.edit().putStringSet("seen_ids", seenExpenseIds).apply()
    }

    val deviceDensity = LocalDensity.current
    val useStackedHeader = deviceDensity.fontScale >= 1.2f
    val comfortableDensity = remember(deviceDensity.density, deviceDensity.fontScale) {
        androidx.compose.ui.unit.Density(
            deviceDensity.density,
            deviceDensity.fontScale.coerceAtMost(1.18f)
        )
    }

    CompositionLocalProvider(LocalDensity provides comfortableDensity) {
    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (useStackedHeader) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
                        TextButton(onClick = onBack) { Text("رجوع", color = SalamaGreen, fontWeight = FontWeight.Bold) }
                        TextButton(onClick = onSignOut) { Text("تغيير الحساب", color = SalamaGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                    Text(
                        "مصروفات $person",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        color = SalamaDark,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        textAlign = TextAlign.Center,
                        maxLines = 2
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onBack) { Text("رجوع", color = SalamaGreen, fontWeight = FontWeight.Bold) }
                    Text("مصروفات $person", color = SalamaDark, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    TextButton(onClick = onSignOut) { Text("تغيير الحساب", color = SalamaGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }

            // Keep the normal page opening position at the top, even when opened from a push notification.
            // The new expense can still be highlighted below without auto-scrolling to it.
            val expenseListState = androidx.compose.foundation.lazy.rememberLazyListState()
            androidx.compose.foundation.lazy.LazyColumn(
                state = expenseListState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 5.dp, bottom = 18.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)
            ) {
                item(key = "financial_summary") {
                    PersonFinancialSummaryCard(
                        funding = if (movementsLoaded) formatExpenseAmount(totalFunding) else "—",
                        expenses = if (movementsLoaded) formatExpenseAmount(totalPersonExpenses) else "—",
                        remaining = if (movementsLoaded) formatExpenseAmount(remainingCustody) else "—"
                    )
                }
                if (loading) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().heightIn(min = 110.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(18.dp), contentAlignment = Alignment.Center) {
                            Text("جارٍ تحميل المصروفات...", color = MutedText, fontSize = 16.sp)
                        }
                    }
                } else if (errorText != null) {
                    item(key = "error") {
                        Box(Modifier.fillMaxWidth().heightIn(min = 110.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(18.dp), contentAlignment = Alignment.Center) {
                            Text("تعذر تحميل المصروفات: $errorText", color = Color(0xFFB45309), textAlign = TextAlign.Center, fontSize = 15.sp)
                        }
                    }
                } else if (activeExpenses.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth().heightIn(min = 110.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(18.dp), contentAlignment = Alignment.Center) {
                            Text("لا توجد مصروفات في العهدة الحالية", color = MutedText, fontSize = 17.sp, textAlign = TextAlign.Center, lineHeight = 26.sp)
                        }
                    }
                } else {
                    expenseDays.forEach { (dayMillis, dayExpenses) ->
                        val dayDate = Date(dayMillis)
                        val dayTotal = dayExpenses.sumOf { it.amount }
                        item(key = "day_header_$dayMillis") {
                            Row(
                                Modifier.fillMaxWidth().background(Color(0xFFE0EEE6), RoundedCornerShape(13.dp)).padding(horizontal = 13.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar", "EG")).format(dayDate), color = SalamaDark, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("${dayExpenses.size} مصروف", color = Color(0xFF547365), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text("${formatExpenseAmount(dayTotal)} ج", color = SalamaGreen, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        items(count = dayExpenses.size, key = { index -> dayExpenses[index].id }) { index ->
                            val item = dayExpenses[index]
                            ExpenseEntryCard(
                                item = item,
                                // A notification-opened expense is marked as new for this viewing session,
                                // even though it is immediately persisted as seen to prevent repeat badges.
                                isNew = item.id in newOnThisVisitExpenseIds || item.id == highlightExpenseId,
                                isHistorical = false,
                                isHighlighted = item.id == highlightExpenseId
                            )
                        }
                    }
                }
                item(key = "closed_periods_footer") {
                    TextButton(
                        onClick = { showClosedPeriods = true },
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp)
                    ) {
                        Text("العهد المغلقة والسجل السابق", color = SalamaGreen, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (canSettle) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                    Button(
                        onClick = {
                            val hasOpenCustody = movementsLoaded && (activeMovements.any { it.amount > 0.0 } || activeExpenses.any { it.amount > 0.0 })
                            if (hasOpenCustody) onSettle() else showNoOpenCustodyDialog = true
                        },
                        enabled = movementsLoaded,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFF4F3), contentColor = Color(0xFFB83232)),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                            Box(Modifier.size(29.dp).background(Color(0xFFFFE2DF), CircleShape), contentAlignment = Alignment.Center) {
                                Text("↻", color = Color(0xFFB83232), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.size(9.dp))
                            Text("تصفية العهدة", color = Color(0xFFB83232), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    }
    if (showNoOpenCustodyDialog) {
        AlertDialog(
            onDismissRequest = { showNoOpenCustodyDialog = false },
            title = { Text("لا توجد عهدة مفتوحة", color = SalamaDark, fontWeight = FontWeight.ExtraBold) },
            text = { Text("لا توجد عهدة مفتوحة حاليًا لهذا الموظف.", color = MutedText, fontSize = 15.sp) },
            confirmButton = { TextButton(onClick = { showNoOpenCustodyDialog = false }) { Text("حسنًا", color = SalamaGreen, fontWeight = FontWeight.Bold) } },
            containerColor = Color.White
        )
    }
}

@Composable
private fun PersonFinancialSummaryCard(
    funding: String,
    expenses: String,
    remaining: String
) {
    // Keep the three figures side by side on every phone. Each card scales
    // its text to the available width instead of changing the layout to a column.
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactFinancialValue("العهدة", funding, Color(0xFFEAF0F7), Color(0xFF315A83), Modifier.weight(1f))
        CompactFinancialValue("المصروفات", expenses, Color(0xFFFFF2E5), Color(0xFFB66A20), Modifier.weight(1f))
        CompactFinancialValue("المتبقي", remaining, Color(0xFFE8F4EC), Color(0xFF23734D), Modifier.weight(1f))
    }
}

@Composable
private fun FinancialSummaryCard() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CompactFinancialValue(
            label = "قيمة العهدة",
            value = "—",
            background = Color(0xFFEAF0F7),
            valueColor = Color(0xFF315A83),
            modifier = Modifier.weight(1f)
        )
        CompactFinancialValue(
            label = "المصروفات",
            value = "—",
            background = Color(0xFFFFF2E5),
            valueColor = Color(0xFFB66A20),
            modifier = Modifier.weight(1f)
        )
        CompactFinancialValue(
            label = "المتبقي",
            value = "—",
            background = Color(0xFFE8F4EC),
            valueColor = Color(0xFF23734D),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CompactFinancialValue(
    label: String,
    value: String,
    background: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .background(background, RoundedCornerShape(14.dp))
            .padding(horizontal = 5.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val availableWidth = (maxWidth.value - 4f).coerceAtLeast(36f)
        // Estimate glyph width conservatively so long amounts remain on one line.
        val labelSize = minOf(17f, availableWidth / (label.length * 0.62f * fontScale)).coerceAtLeast(9f)
        val valueSize = minOf(24f, availableWidth / (value.length.coerceAtLeast(1) * 0.61f * fontScale)).coerceAtLeast(9f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                label,
                modifier = Modifier.fillMaxWidth(),
                color = SalamaDark,
                fontSize = labelSize.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                value,
                modifier = Modifier.fillMaxWidth(),
                color = if (value.trim().startsWith("-")) Color(0xFFB83232) else valueColor,
                fontSize = valueSize.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Ltr)
            )
        }
    }
}

@Composable
private fun SimplePlaceholderPage(title: String, description: String, onBack: () -> Unit) {
    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(18.dp))
            Text(title, color = SalamaDark, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(24.dp))
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                Text(description, modifier = Modifier.padding(22.dp), color = MutedText, fontSize = 16.sp, lineHeight = 25.sp, textAlign = TextAlign.Center)
            }
            Spacer(modifier = Modifier.height(24.dp))
            TextButton(onClick = onBack) { Text("رجوع", color = SalamaGreen, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun FactoryLogoMark() {
    Box(
        modifier = Modifier
            .size(88.dp)
            .background(
                brush = androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(Color(0xFF21866A), Color(0xFF104C3E))
                ),
                shape = RoundedCornerShape(26.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(54.dp)) {
            val w = size.width
            val h = size.height
            val white = Color.White
            val stroke = 3.2.dp.toPx()
            // Factory roof and chimney
            drawLine(white, Offset(w * .12f, h * .43f), Offset(w * .43f, h * .20f), stroke)
            drawLine(white, Offset(w * .43f, h * .20f), Offset(w * .68f, h * .40f), stroke)
            drawLine(white, Offset(w * .68f, h * .40f), Offset(w * .88f, h * .27f), stroke)
            drawLine(white, Offset(w * .88f, h * .27f), Offset(w * .88f, h * .82f), stroke)
            drawLine(white, Offset(w * .12f, h * .43f), Offset(w * .12f, h * .82f), stroke)
            drawLine(white, Offset(w * .12f, h * .82f), Offset(w * .88f, h * .82f), stroke)
            drawLine(white, Offset(w * .72f, h * .30f), Offset(w * .72f, h * .08f), stroke)
            // Factory windows and door
            drawLine(white, Offset(w * .27f, h * .57f), Offset(w * .27f, h * .68f), stroke)
            drawLine(white, Offset(w * .43f, h * .57f), Offset(w * .43f, h * .68f), stroke)
            drawLine(white, Offset(w * .59f, h * .57f), Offset(w * .59f, h * .68f), stroke)
            drawLine(white, Offset(w * .76f, h * .57f), Offset(w * .76f, h * .68f), stroke)
        }
    }
}

@Composable
private fun LoginScreen(
    notificationTarget: NotificationTarget? = null,
    onNotificationHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("custody_app", Context.MODE_PRIVATE) }
    var signedInAccount by remember {
        mutableStateOf(
            if (FirebaseAuth.getInstance().currentUser != null) {
                findAccountByName(
                    preferences.getString("selected_employee_name", null).orEmpty(),
                    preferences.getString("selected_code", null).orEmpty()
                )
            } else null
        )
    }

    if (signedInAccount != null) {
        SignedInScreen(
            account = signedInAccount!!,
            notificationTarget = notificationTarget,
            onNotificationHandled = onNotificationHandled,
            onSignOut = {
            FirebaseAuth.getInstance().signOut()
            preferences.edit().remove("selected_code").remove("selected_employee_name").apply()
            signedInAccount = null
        })
        return
    }
    var accessCode by remember { mutableStateOf("") }
    var showCode by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val uriHandler = LocalUriHandler.current
    val whatsappUrl = "https://wa.me/201212663313"

    Surface(modifier = Modifier.fillMaxSize(), color = PageBackground) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(230.dp)
                    .background(
                        brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color(0xFFE1F0E9), PageBackground)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                FactoryLogoMark()
                Spacer(modifier = Modifier.height(15.dp))
                Text(
                    text = "مصنع السلامة",
                    color = SalamaDark,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = "إدارة العُهد والمصروفات",
                    color = SalamaGreen,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "كل حساباتك ومصروفاتك في مكان واحد",
                    color = MutedText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(28.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(22.dp),
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            text = "أهلاً بيك 👋",
                            color = SalamaDark,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(7.dp))
                        Text(
                            text = "اكتب رمز الدخول بتاعك علشان تدخل على حسابك.",
                            color = MutedText,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(22.dp))
                        Text(
                            text = "رمز الدخول",
                            color = SalamaDark,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = accessCode,
                            onValueChange = {
                                accessCode = it
                                message = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("اكتب الرمز هنا") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = if (showCode) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showCode = !showCode }) {
                                    Text(if (showCode) "إخفاء" else "إظهار", color = SalamaGreen)
                                }
                            },
                            shape = RoundedCornerShape(15.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SalamaGreen,
                                unfocusedBorderColor = Color(0xFFD7E2DC),
                                cursorColor = SalamaGreen
                            )
                        )
                        Spacer(modifier = Modifier.height(17.dp))
                        Button(
                            onClick = {
                                val submittedCode = accessCode.trim()
                                if (!submittedCode.matches(Regex("^[0-9]{4,6}$"))) {
                                    message = "اكتب كود الموظف الصحيح المكوّن من 4 إلى 6 أرقام."
                                } else {
                                    message = "جارٍ التحقق من كود الدخول..."
                                    Thread {
                                        var employeeName: String? = null
                                        var customToken: String? = null
                                        var serverError: String? = null
                                        try {
                                            val connection = (URL("https://alsalama-auth.amrsamy6000.workers.dev/login").openConnection() as HttpURLConnection).apply {
                                                requestMethod = "POST"
                                                connectTimeout = 15000
                                                readTimeout = 15000
                                                doOutput = true
                                                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                                            }
                                            try {
                                                connection.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                                                    writer.write(JSONObject().put("code", submittedCode).toString())
                                                }
                                                val status = connection.responseCode
                                                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                                                val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                                                val response = JSONObject(responseText.ifBlank { "{}" })
                                                if (status in 200..299) {
                                                    employeeName = response.optString("employeeName").takeIf { it.isNotBlank() }
                                                    customToken = response.optString("customToken").takeIf { it.isNotBlank() }
                                                } else {
                                                    serverError = when (response.optString("error")) {
                                                        "invalid_code" -> "كود الموظف غير صحيح أو غير مسجل."
                                                        "too_many_attempts" -> "محاولات كثيرة. انتظر قليلًا ثم حاول مرة أخرى."
                                                        "server_configuration_error", "token_creation_failed" -> "تعذر إتمام تسجيل الدخول بسبب إعدادات الخدمة."
                                                        else -> "تعذر التحقق من كود الدخول (HTTP $status)."
                                                    }
                                                }
                                            } finally {
                                                connection.disconnect()
                                            }
                                        } catch (_: Exception) {
                                            serverError = "تعذر الاتصال بخدمة تسجيل الدخول. تحقق من الإنترنت وحاول مرة أخرى."
                                        }

                                        Handler(Looper.getMainLooper()).post {
                                            val token = customToken
                                            val name = employeeName
                                            if (token != null && name != null) {
                                                val account = findAccountByName(name, submittedCode)
                                                if (account == null) {
                                                    message = "تم التحقق من الكود، لكن الحساب غير مربوط بصلاحية داخل التطبيق. تواصل مع الإدارة."
                                                } else {
                                                    FirebaseAuth.getInstance().signInWithCustomToken(token)
                                                        .addOnSuccessListener {
                                                            SalamaPush.registerCurrentDevice()
                                                            preferences.edit()
                                                                .putString("selected_code", submittedCode)
                                                                .putString("selected_employee_name", name)
                                                                .apply()
                                                            signedInAccount = account
                                                            accessCode = ""
                                                            message = null
                                                        }
                                                        .addOnFailureListener {
                                                            message = "تم التحقق من الكود لكن تعذر فتح جلسة Firebase. حاول مرة أخرى."
                                                        }
                                                }
                                            } else {
                                                message = serverError ?: "تعذر التحقق من كود الدخول."
                                            }
                                        }
                                    }.start()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SalamaGreen)
                        ) {
                            Text(
                                "دخول لحسابي",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (message != null) {
                            Spacer(modifier = Modifier.height(13.dp))
                            Text(
                                text = message.orEmpty(),
                                color = Color(0xFF94651F),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE6F1EC)),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text("💡", fontSize = 21.sp)
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(
                                text = "تدخل إزاي؟",
                                color = SalamaDark,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "اكتب الكود اللي استلمته من عمرو هنداوي، وبعدها دوس على «دخول لحسابي». ومتعرّفش الكود بتاعك لأي حد.",
                                color = Color(0xFF52675E),
                                fontSize = 13.sp,
                                lineHeight = 21.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "نسيت رمز الدخول بتاعك؟",
                    color = MutedText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = { uriHandler.openUri(whatsappUrl) }
                ) {
                    Text(
                        text = "💬 كلم عمرو من هنا على واتساب",
                        color = SalamaGreen,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "مصنع السلامة  •  نظام داخلي",
                    color = Color(0xFF9AA9A2),
                    fontSize = 11.sp
                )
            }
        }
    }
}
