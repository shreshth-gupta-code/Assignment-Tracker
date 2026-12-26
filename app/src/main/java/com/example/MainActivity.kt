package com.example

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.window.Dialog
import com.example.data.Assignment
import com.example.receiver.AlarmPlayerManager
import com.example.ui.AssignmentViewModel
import com.example.ui.theme.MyApplicationTheme
import com.example.widget.AssignmentWidgetProvider
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val sharedPreferences = remember { context.getSharedPreferences("assignment_tracker_settings", Context.MODE_PRIVATE) }
            var themeMode by remember { mutableStateOf(sharedPreferences.getString("theme_mode", "system") ?: "system") }
            val isDark = when (themeMode) {
                "dark" -> true
                "light" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }
            MyApplicationTheme(darkTheme = isDark) {
                AssignmentTrackerApp(
                    themeMode = themeMode,
                    onThemeModeChange = { newMode ->
                        themeMode = newMode
                        sharedPreferences.edit { putString("theme_mode", newMode) }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssignmentTrackerApp(
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    viewModel: AssignmentViewModel = viewModel()
) {
    val context = LocalContext.current
    
    // Status Flow data
    val pendingList by viewModel.pendingAssignments.collectAsState()
    val completedList by viewModel.completedAssignments.collectAsState()

    // Screen tabs & UI state
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    
    // Dialog / Modal state
    var isFormOpen by remember { mutableStateOf(false) }
    var editingAssignment by remember { mutableStateOf<Assignment?>(null) }
    
    // Custom settings state variables
    var isSettingsOpen by remember { mutableStateOf(false) }
    val sharedPreferences = remember { context.getSharedPreferences("assignment_tracker_settings", Context.MODE_PRIVATE) }
    var alarmVolume by remember { mutableStateOf(sharedPreferences.getFloat("alarm_volume", 0.8f)) }
    var alarmBuzzDuration by remember { mutableStateOf(sharedPreferences.getInt("alarm_buzz_duration", 8)) }
    var alarmToneUriStr by remember { mutableStateOf(sharedPreferences.getString("alarm_tone_uri", null)) }
    var alarmMode by remember { mutableStateOf(sharedPreferences.getString("alarm_mode", "alarm") ?: "alarm") }
    var autoDeleteEnabled by remember { mutableStateOf(sharedPreferences.getBoolean("auto_delete_enabled", false)) }
    var autoDeleteDays by remember { mutableStateOf(sharedPreferences.getInt("auto_delete_days", 30)) }
    var widgetTheme by remember {
        mutableStateOf(
            sharedPreferences.getString(
                AssignmentWidgetProvider.KEY_WIDGET_THEME,
                AssignmentWidgetProvider.THEME_DEFAULT
            ) ?: AssignmentWidgetProvider.THEME_DEFAULT
        )
    }
    var widgetOpacity by remember {
        mutableStateOf(sharedPreferences.getInt(AssignmentWidgetProvider.KEY_WIDGET_OPACITY, 25))
    }
    var isStatsExpanded by remember { mutableStateOf(false) }

    // Android 13+ Notification permission checking
    var hasPostNotificationPermission by remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mutableStateOf(
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            )
        } else {
            mutableStateOf(true)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasPostNotificationPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPostNotificationPermission) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("assignment_tracker_scaffold"),
        topBar = {
            Column(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 4.dp)
            ) {
                // Top Meta row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_app_logo),
                            contentDescription = "Assignment Tracker Logo",
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                        )
                        Text(
                            text = "ASSIGNMENT TRACKER",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.8.sp
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Add Assignment button
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFD0BCFF))
                                .clickable {
                                    editingAssignment = null
                                    isFormOpen = true
                                }
                                .testTag("toolbar_add_assignment_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add Assignment",
                                tint = Color(0xFF21005D),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Settings button
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEADDFF))
                                .clickable { isSettingsOpen = true }
                                .testTag("settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Settings,
                                contentDescription = "Settings",
                                tint = Color(0xFF21005D),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                
                // Row with giant "TASKS" headline and the expand/dropout menu icon
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TASKS",
                        style = MaterialTheme.typography.displayLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    // Dropout menu icon below settings icon
                    IconButton(
                        onClick = { isStatsExpanded = !isStatsExpanded },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (isStatsExpanded) MaterialTheme.colorScheme.primaryContainer 
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                            .testTag("stats_expand_button")
                    ) {
                        Icon(
                            imageVector = if (isStatsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isStatsExpanded) "Minimize tracker and progress" else "Expand tracker and progress",
                            tint = if (isStatsExpanded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Computation variables for Progress and Weekly Tracker
                val totalCount = pendingList.size + completedList.size
                val progress = if (totalCount > 0) completedList.size.toFloat() / totalCount else 0.0f
                val progressPercent = (progress * 100).toInt()

                val (weeklyPending, weeklyInProgress, weeklyCompleted) = remember(pendingList, completedList) {
                    val calendar = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val todayDayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
                    val daysToMonday = if (todayDayOfWeek == Calendar.SUNDAY) -6 else -(todayDayOfWeek - Calendar.MONDAY)
                    calendar.add(Calendar.DAY_OF_YEAR, daysToMonday)
                    val startOfWeek = calendar.timeInMillis
                    calendar.add(Calendar.DAY_OF_YEAR, 7)
                    val endOfWeek = calendar.timeInMillis

                    val weeklyTasks = (pendingList + completedList).filter { it.deadline in startOfWeek until endOfWeek }

                    val completed = weeklyTasks.filter { it.isCompleted }.size
                    val inProgress = weeklyTasks.filter { !it.isCompleted && (it.priority == "High" || it.priority == "Medium") }.size
                    val pending = weeklyTasks.filter { !it.isCompleted && it.priority == "Low" }.size

                    Triple(pending, inProgress, completed)
                }

                AnimatedVisibility(
                    visible = isStatsExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column {
                        // Motivation Progress Bar
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                            ),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "Your Progress",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        Text(
                                            text = "${completedList.size} of $totalCount completed",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        )
                                    }
                                    Text(
                                        text = "$progressPercent%",
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape),
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = when {
                                        progressPercent == 100 && totalCount > 0 -> "Perfect score! All caught up! 🎉"
                                        progressPercent >= 75 -> "Almost there! Incredible effort! 💪"
                                        progressPercent >= 50 -> "Halfway done! Keep the momentum! 🚀"
                                        progressPercent > 0 -> "Great start! You got this! 👍"
                                        totalCount == 0 -> "Add assignments to begin your target! 📝"
                                        else -> "Let's finish the first priority task! 🎯"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        // Weekly Tracker Card
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DateRange,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Weekly Activity Tracker",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                
                                Spacer(modifier = Modifier.height(16.dp))
                                
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(90.dp)
                                            .weight(1f)
                                    ) {
                                        val weeklyTotal = weeklyPending + weeklyInProgress + weeklyCompleted
                                        WeeklyTaskDonutChart(
                                            pending = weeklyPending,
                                            inProgress = weeklyInProgress,
                                            completed = weeklyCompleted,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "$weeklyTotal",
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Black,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "Tasks",
                                                style = MaterialTheme.typography.bodySmall,
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    
                                    Spacer(modifier = Modifier.width(20.dp))
                                    
                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1.3f)
                                    ) {
                                        WeeklyMetricRow(
                                            label = "Completed",
                                            count = weeklyCompleted,
                                            color = Color(0xFF4CAF50)
                                        )
                                        WeeklyMetricRow(
                                            label = "In Progress",
                                            count = weeklyInProgress,
                                            color = Color(0xFFFF9800)
                                        )
                                        WeeklyMetricRow(
                                            label = "Pending",
                                            count = weeklyPending,
                                            color = Color(0xFF2196F3)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Search Bar in rounded pill container
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search assignments...", color = Color(0xFF49454F).copy(alpha = 0.7f), fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = Color(0xFF49454F)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear", tint = Color(0xFF49454F))
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFFF3EDF7),
                        unfocusedContainerColor = Color(0xFFF3EDF7),
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color(0xFFCAC4D0),
                        focusedTextColor = MaterialTheme.colorScheme.onBackground,
                        unfocusedTextColor = MaterialTheme.colorScheme.onBackground
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp)
                        .testTag("search_bar"),
                    shape = RoundedCornerShape(24.dp),
                    singleLine = true
                )

                // Custom Tab Switch buttons matching HTML:
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { selectedTab = 0 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedTab == 0) Color(0xFF6750A4) else Color(0xFFF3EDF7),
                            contentColor = if (selectedTab == 0) Color(0xFFFFFFFF) else Color(0xFF49454F)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("active_tab_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("Active", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (pendingList.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(if (selectedTab == 0) Color.White else Color(0xFF6750A4))
                                ) {
                                    Text(
                                        text = pendingList.size.toString(),
                                        color = if (selectedTab == 0) Color(0xFF6750A4) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { selectedTab = 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selectedTab == 1) Color(0xFF6750A4) else Color(0xFFF3EDF7),
                            contentColor = if (selectedTab == 1) Color(0xFFFFFFFF) else Color(0xFF49454F)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(vertical = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("done_tab_btn")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("Done", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (completedList.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(if (selectedTab == 1) Color.White else Color(0xFF49454F))
                                ) {
                                    Text(
                                        text = completedList.size.toString(),
                                        color = if (selectedTab == 1) Color(0xFF6750A4) else Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            color = MaterialTheme.colorScheme.background
        ) {
            val showList = if (selectedTab == 0) pendingList else completedList
            val filteredShowList = showList.filter {
                it.name.contains(searchQuery, ignoreCase = true) ||
                        it.description.contains(searchQuery, ignoreCase = true)
            }

            if (filteredShowList.isEmpty()) {
                EmptyStateView(
                    isSearch = searchQuery.isNotEmpty(),
                    isPendingTab = selectedTab == 0,
                    onAddNewClick = {
                        editingAssignment = null
                        isFormOpen = true
                    }
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        // Beautiful stats dashboard bar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFFF3EDF7))
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF6750A4))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "${pendingList.size} Pending Tasks",
                                fontWeight = FontWeight.Black,
                                fontSize = 14.sp,
                                color = Color(0xFF1C1B1F)
                            )
                        }
                    }

                    items(filteredShowList, key = { it.id }) { assignment ->
                        AssignmentCard(
                            assignment = assignment,
                            onToggleComplete = { viewModel.toggleCompleted(assignment) },
                            onEdit = {
                                editingAssignment = assignment
                                isFormOpen = true
                            },
                            onDelete = { viewModel.deleteAssignment(assignment) }
                        )
                    }
                }
            }
        }

        // Add / Edit Modal Dial Form
        if (isFormOpen) {
            AssignmentFormDialog(
                assignment = editingAssignment,
                onDismiss = { isFormOpen = false },
                onSave = { name, desc, deadline, hasAlarm, alarmMinutesBefore, priority, alertTimesStr, hasRepeat, repeatDeadline ->
                    val current = editingAssignment
                    if (current == null) {
                        viewModel.addAssignment(name, desc, deadline, hasAlarm, alarmMinutesBefore, priority, alertTimesStr, hasRepeat, repeatDeadline)
                    } else {
                        viewModel.updateAssignment(
                            current.copy(
                                name = name,
                                description = desc,
                                deadline = deadline,
                                hasAlarm = hasAlarm,
                                alarmMinutesBefore = alarmMinutesBefore,
                                priority = priority,
                                alertTimesStr = alertTimesStr,
                                hasRepeat = hasRepeat,
                                repeatDeadline = repeatDeadline
                            )
                        )
                    }
                    isFormOpen = false
                }
            )
        }

        // Settings Modal Dialog
        SettingsDialog(
            isOpen = isSettingsOpen,
            onDismiss = { isSettingsOpen = false },
            themeMode = themeMode,
            onThemeModeChange = onThemeModeChange,
            alarmVolume = alarmVolume,
            onAlarmVolumeChange = { vol ->
                alarmVolume = vol
                sharedPreferences.edit { putFloat("alarm_volume", vol) }
            },
            alarmBuzzDuration = alarmBuzzDuration,
            onAlarmBuzzDurationChange = { dur ->
                alarmBuzzDuration = dur
                sharedPreferences.edit { putInt("alarm_buzz_duration", dur) }
            },
            alarmToneUriStr = alarmToneUriStr,
            onAlarmToneUriChange = { uri ->
                alarmToneUriStr = uri
                sharedPreferences.edit { putString("alarm_tone_uri", uri) }
            },
            alarmMode = alarmMode,
            onAlarmModeChange = { mode ->
                alarmMode = mode
                sharedPreferences.edit { putString("alarm_mode", mode) }
            },
            autoDeleteEnabled = autoDeleteEnabled,
            onAutoDeleteEnabledChange = { enabled ->
                autoDeleteEnabled = enabled
                sharedPreferences.edit { putBoolean("auto_delete_enabled", enabled) }
                viewModel.runAutoDelete()
            },
            autoDeleteDays = autoDeleteDays,
            onAutoDeleteDaysChange = { days ->
                autoDeleteDays = days
                sharedPreferences.edit { putInt("auto_delete_days", days) }
                viewModel.runAutoDelete()
            },
            widgetTheme = widgetTheme,
            onWidgetThemeChange = { theme ->
                widgetTheme = theme
                sharedPreferences.edit {
                    putString(AssignmentWidgetProvider.KEY_WIDGET_THEME, theme)
                }
                viewModel.refreshWidgets()
            },
            widgetOpacity = widgetOpacity,
            onWidgetOpacityChange = { opacity ->
                widgetOpacity = opacity
                sharedPreferences.edit {
                    putInt(AssignmentWidgetProvider.KEY_WIDGET_OPACITY, opacity)
                }
                viewModel.refreshWidgets()
            }
        )
    }
}

@Composable
fun AssignmentCard(
    assignment: Assignment,
    onToggleComplete: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    val timeLeftMs = assignment.deadline - System.currentTimeMillis()
    val isUrgent = !assignment.isCompleted && timeLeftMs > 0 && run {
        val cal1 = Calendar.getInstance().apply { timeInMillis = assignment.deadline }
        val cal2 = Calendar.getInstance()
        cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) && cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }
    val isOverdue = !assignment.isCompleted && timeLeftMs <= 0

    // Curated Bold Typography Color Palette for individual card states
    val (backgroundColor, borderColor, accentColor, opacityAlpha) = when {
        assignment.isCompleted -> {
            Quadruple(
                Color(0xFFF3EDF7),
                Color(0xFFCAC4D0),
                Color(0xFF1C1B1F),
                0.75f
            )
        }
        isOverdue || isUrgent -> {
            Quadruple(
                Color(0xFFFFDAD6),
                Color(0xFFFFB4AB),
                Color(0xFF410002),
                1.0f
            )
        }
        else -> {
            Quadruple(
                Color(0xFFEADDFF),
                Color(0xFFD0BCFF),
                Color(0xFF21005D),
                1.0f
            )
        }
    }

    val sdfDate = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    val sdfTime = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("assignment_card_${assignment.id}")
            .clip(RoundedCornerShape(24.dp))
            .clickable { expanded = !expanded },
        border = BorderStroke(1.dp, borderColor),
        colors = CardDefaults.cardColors(
            containerColor = backgroundColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        if (!assignment.isCompleted) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isOverdue) "OVERDUE" else if (isUrgent) "PRIORITY ONE" else "UPCOMING",
                                    color = accentColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.sp
                                )
                            }
                        }

                        // Priority Badge
                        val (pBg, pFg) = when (assignment.priority) {
                            "High" -> Color(0xFFFFD2D2) to Color(0xFF900C3F)
                            "Low" -> Color(0xFFD4EDDA) to Color(0xFF155724)
                            else -> Color(0xFFFFEAA7) to Color(0xFFD68910)
                        }
                        Box(
                            modifier = Modifier
                                .background(pBg, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = assignment.priority.uppercase(),
                                color = pFg,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }

                    // Task Name heading
                    Text(
                        text = assignment.name,
                        fontWeight = FontWeight.Black,
                        fontSize = if (assignment.isCompleted) 20.sp else 24.sp,
                        color = accentColor,
                        textDecoration = if (assignment.isCompleted) TextDecoration.LineThrough else null,
                        lineHeight = 28.sp,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )

                    // Brief description snippet
                    if (assignment.description.isNotBlank()) {
                        Text(
                            text = assignment.description,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = accentColor.copy(alpha = 0.7f),
                            maxLines = if (expanded) 8 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Checkbox Action box on the right
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(start = 12.dp, top = 4.dp)
                        .size(24.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(
                            width = 2.dp,
                            color = accentColor,
                            shape = RoundedCornerShape(6.dp)
                        )
                        .clickable { onToggleComplete() }
                ) {
                    if (assignment.isCompleted) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Completed",
                            tint = accentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Left side: pill indicator
                if (isOverdue || isUrgent) {
                    Text(
                        text = if (isOverdue) "OVERDUE" else "DUE TODAY",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier
                            .background(Color(0xFFBA1A1A), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                } else if (!assignment.isCompleted) {
                    Text(
                        text = sdfDate.format(Date(assignment.deadline)),
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                } else {
                    Text(
                        text = "Completed",
                        color = accentColor.copy(alpha = 0.6f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Right side: deadline hours
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = null,
                        tint = accentColor.copy(alpha = 0.8f),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = sdfTime.format(Date(assignment.deadline)),
                        color = accentColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Expanded controls
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    HorizontalDivider(thickness = 0.5.dp, color = accentColor.copy(alpha = 0.2f))
                    Spacer(modifier = Modifier.height(8.dp))

                    if ((assignment.hasAlarm || !assignment.alertTimesStr.isNullOrBlank()) && !assignment.isCompleted) {
                        val sdf = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }
                        val alertsText = remember(assignment.alertTimesStr, assignment.alarmMinutesBefore) {
                            if (!assignment.alertTimesStr.isNullOrBlank()) {
                                assignment.alertTimesStr.split(",")
                                    .mapNotNull { it.trim().toLongOrNull() }
                                    .sorted()
                                    .joinToString(", ") {
                                        val cal = Calendar.getInstance().apply { timeInMillis = it }
                                        sdf.format(cal.time)
                                    }
                            } else {
                                formatAlarmTrigger(assignment.alarmMinutesBefore)
                            }
                        }
                        if (alertsText.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = "Alarm trigger description",
                                    tint = accentColor.copy(alpha = 0.8f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Alerts set: $alertsText",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(
                            onClick = onEdit,
                            colors = ButtonDefaults.textButtonColors(contentColor = accentColor)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Edit")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = if (assignment.isCompleted) Color(0xFFBA1A1A) else accentColor)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Delete")
                        }
                    }
                }
            }
        }
    }
}

// Simple quad tuple class helper for cleaner code representation
data class Quadruple<out A, out B, out C, out D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)

@Composable
fun AssignmentFormDialog(
    assignment: Assignment?,
    onDismiss: () -> Unit,
    onSave: (name: String, desc: String, deadline: Long, hasAlarm: Boolean, alarmMinutesBefore: Int, priority: String, alertTimesStr: String, hasRepeat: Boolean, repeatDeadline: Long) -> Unit
) {
    val context = LocalContext.current
    
    var name by remember { mutableStateOf(assignment?.name ?: "") }
    var description by remember { mutableStateOf(assignment?.description ?: "") }
    var priority by remember { mutableStateOf(assignment?.priority ?: "Medium") }
    
    // Calendar & deadline scheduling states
    val calendar = remember {
        Calendar.getInstance().apply {
            timeInMillis = assignment?.deadline ?: (System.currentTimeMillis() + 2 * 60 * 60 * 1000) // Default 2 hours ahead
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    
    var deadlineDateStr by remember {
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        mutableStateOf(sdf.format(calendar.time))
    }
    var deadlineTimeStr by remember {
        val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
        mutableStateOf(sdf.format(calendar.time))
    }
    var deadlineIsPm by remember { mutableStateOf(calendar.get(Calendar.AM_PM) == Calendar.PM) }

    var hasRepeat by remember { mutableStateOf(assignment?.hasRepeat ?: false) }
    
    val repeatCalendar = remember {
        Calendar.getInstance().apply {
            if (assignment != null && assignment.hasRepeat) {
                timeInMillis = assignment.repeatDeadline
            } else {
                timeInMillis = calendar.timeInMillis + 24 * 60 * 60 * 1000L
            }
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    
    var repeatDateStr by remember {
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        mutableStateOf(sdf.format(repeatCalendar.time))
    }
    
    var repeatTimeStr by remember {
        val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
        mutableStateOf(sdf.format(repeatCalendar.time))
    }
    
    var repeatIsPm by remember { mutableStateOf(repeatCalendar.get(Calendar.AM_PM) == Calendar.PM) }

    var repeatOption by remember {
        val initialOption = if (assignment != null && assignment.hasRepeat && assignment.repeatDeadline > assignment.deadline) {
            val calD = Calendar.getInstance().apply { timeInMillis = assignment.deadline }
            val calR = Calendar.getInstance().apply { timeInMillis = assignment.repeatDeadline }
            val yearDiff = calR.get(Calendar.YEAR) - calD.get(Calendar.YEAR)
            val dayDiff = ((assignment.repeatDeadline - assignment.deadline) / (24 * 60 * 60 * 1000L)).toInt()
            if (yearDiff >= 1 && calR.get(Calendar.MONTH) == calD.get(Calendar.MONTH) && calR.get(Calendar.DAY_OF_MONTH) == calD.get(Calendar.DAY_OF_MONTH)) {
                "yearly"
            } else if (dayDiff == 1) {
                "daily"
            } else {
                "custom_days"
            }
        } else {
            "daily"
        }
        mutableStateOf(initialOption)
    }

    var customRepeatDays by remember {
        val initialDays = if (assignment != null && assignment.hasRepeat && assignment.repeatDeadline > assignment.deadline) {
            val diffMs = assignment.repeatDeadline - assignment.deadline
            val days = (diffMs / (24 * 60 * 60 * 1000L)).toInt()
            if (days > 0) days else 7
        } else {
            7
        }
        mutableStateOf(initialDays)
    }

    var customRepeatDaysText by remember {
        mutableStateOf(customRepeatDays.toString())
    }

    val updateRepeatCalendar: (mode: String, days: Int) -> Unit = { mode, days ->
        val targetCal = Calendar.getInstance().apply {
            timeInMillis = calendar.timeInMillis
        }
        when (mode) {
            "daily" -> targetCal.add(Calendar.DAY_OF_YEAR, 1)
            "yearly" -> targetCal.add(Calendar.YEAR, 1)
            "custom_days" -> targetCal.add(Calendar.DAY_OF_YEAR, days.coerceAtLeast(1))
            "custom_date" -> {
                // Keep the existing repeatCalendar date/time if already after deadline, or default to +1 day
                if (repeatCalendar.timeInMillis <= calendar.timeInMillis) {
                    targetCal.add(Calendar.DAY_OF_YEAR, 1)
                } else {
                    targetCal.timeInMillis = repeatCalendar.timeInMillis
                }
            }
        }
        val curHour = repeatCalendar.get(Calendar.HOUR_OF_DAY)
        val curMinute = repeatCalendar.get(Calendar.MINUTE)
        targetCal.set(Calendar.HOUR_OF_DAY, curHour)
        targetCal.set(Calendar.MINUTE, curMinute)
        targetCal.set(Calendar.SECOND, 0)
        targetCal.set(Calendar.MILLISECOND, 0)

        repeatCalendar.timeInMillis = targetCal.timeInMillis
        val sdfD = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        val sdfT = SimpleDateFormat("hh:mm", Locale.getDefault())
        repeatDateStr = sdfD.format(repeatCalendar.time)
        repeatTimeStr = sdfT.format(repeatCalendar.time)
        repeatIsPm = repeatCalendar.get(Calendar.AM_PM) == Calendar.PM
    }

    val syncRepeatDefault = {
        updateRepeatCalendar(repeatOption, customRepeatDays)
    }

    // Dynamic Multi-Alert timestamps (Long ms) state
    var alertTimes by remember {
        val initialList = if (assignment != null) {
            val list = if (assignment.alertTimesStr.isNullOrBlank()) {
                emptyList()
            } else {
                assignment.alertTimesStr.split(",").mapNotNull { it.trim().toLongOrNull() }.sorted()
            }
            if (list.isEmpty() && assignment.hasAlarm) {
                listOf(assignment.deadline - (assignment.alarmMinutesBefore * 60L * 1000L))
            } else {
                list
            }
        } else {
            // New assignment starts with one default alert dial (e.g. 1 hour before deadline)
            val defTime = (System.currentTimeMillis() + 2 * 60 * 60 * 1000) - (60L * 60 * 1000)
            listOf(defTime)
        }
        mutableStateOf(initialList)
    }

    var editingAlertIndex by remember { mutableStateOf<Int?>(null) }

    var showErrorMsg by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxWidth(0.95f),
        title = {
            Text(
                text = if (assignment == null) "New Assignment" else "Modify Assignment",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Assignment Name") },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        singleLine = true
                    )
                }

                item {
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text("Description") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                item {
                    Text("Priority Level", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val priorities = listOf("High", "Medium", "Low")
                        val colorsMap = mapOf(
                            "High" to Color(0xFFFFD2D2),
                            "Medium" to Color(0xFFFFEAA7),
                            "Low" to Color(0xFFD4EDDA)
                        )
                        val textColorsMap = mapOf(
                            "High" to Color(0xFF900C3F),
                            "Medium" to Color(0xFFD68910),
                            "Low" to Color(0xFF155724)
                        )
                        priorities.forEach { level ->
                            val isSelected = priority == level
                            val containerColor = if (isSelected) {
                                colorsMap[level] ?: MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            }
                            val contentColor = if (isSelected) {
                                textColorsMap[level] ?: MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            OutlinedButton(
                                onClick = { priority = level },
                                modifier = Modifier.weight(1f),
                                border = if (isSelected) BorderStroke(1.5.dp, textColorsMap[level] ?: MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = containerColor,
                                    contentColor = contentColor
                                ),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = level,
                                    fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium,
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                item {
                    Text("Deadline", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, year, month, day ->
                                        calendar.set(Calendar.YEAR, year)
                                        calendar.set(Calendar.MONTH, month)
                                        calendar.set(Calendar.DAY_OF_MONTH, day)
                                        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                                        deadlineDateStr = sdf.format(calendar.time)
                                        syncRepeatDefault()
                                    },
                                    calendar.get(Calendar.YEAR),
                                    calendar.get(Calendar.MONTH),
                                    calendar.get(Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(deadlineDateStr, fontSize = 12.sp, maxLines = 1)
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    TimePickerDialog(
                                        context,
                                        { _, hour, minute ->
                                            calendar.set(Calendar.HOUR_OF_DAY, hour)
                                            calendar.set(Calendar.MINUTE, minute)
                                            calendar.set(Calendar.SECOND, 0)
                                            calendar.set(Calendar.MILLISECOND, 0)
                                            val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
                                            deadlineTimeStr = sdf.format(calendar.time)
                                            deadlineIsPm = (hour >= 12)
                                            syncRepeatDefault()
                                        },
                                        calendar.get(Calendar.HOUR_OF_DAY),
                                        calendar.get(Calendar.MINUTE),
                                        false
                                    ).show()
                                },
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(deadlineTimeStr, fontSize = 12.sp, maxLines = 1)
                            }

                            // AM/PM dial selector
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf("AM", "PM").forEach { label ->
                                    val isLabelPm = (label == "PM")
                                    val isSelected = (deadlineIsPm == isLabelPm)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable {
                                                deadlineIsPm = isLabelPm
                                                val currentHour12 = calendar.get(Calendar.HOUR)
                                                val currentMinute = calendar.get(Calendar.MINUTE)
                                                if (isLabelPm) {
                                                    calendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 12 else currentHour12 + 12)
                                                } else {
                                                    calendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 0 else currentHour12)
                                                }
                                                calendar.set(Calendar.MINUTE, currentMinute)
                                                syncRepeatDefault()
                                            }
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Repeat",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            
                            // Yes/No dial selector (like AM/PM)
                            Row(
                                modifier = Modifier
                                    .width(120.dp)
                                    .height(40.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf("Yes", "No").forEach { label ->
                                    val isLabelYes = (label == "Yes")
                                    val isSelected = (hasRepeat == isLabelYes)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(
                                                if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable {
                                                hasRepeat = isLabelYes
                                                if (isLabelYes) {
                                                    updateRepeatCalendar(repeatOption, customRepeatDays)
                                                }
                                            }
                                            .padding(vertical = 4.dp)
                                            .testTag("repeat_${label.lowercase()}_btn")
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // Repeat configuration options (Daily, Yearly, Custom Days) and pickers
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (hasRepeat) 1f else 0.5f)
                        ) {
                            // Repeat Mode Selector Buttons - Row 1: Daily and Custom Days
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Daily Option Button
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            repeatOption = "daily"
                                            updateRepeatCalendar("daily", customRepeatDays)
                                        }
                                    },
                                    enabled = hasRepeat,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (repeatOption == "daily" && hasRepeat) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (repeatOption == "daily" && hasRepeat) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("repeat_daily_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("Daily", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // Custom Days Option Button
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            repeatOption = "custom_days"
                                            updateRepeatCalendar("custom_days", customRepeatDays)
                                        }
                                    },
                                    enabled = hasRepeat,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (repeatOption == "custom_days" && hasRepeat) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (repeatOption == "custom_days" && hasRepeat) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("repeat_custom_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("Custom Days", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // Repeat Mode Selector Buttons - Row 2: Yearly and Custom Date
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // Yearly Option Button
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            repeatOption = "yearly"
                                            updateRepeatCalendar("yearly", customRepeatDays)
                                        }
                                    },
                                    enabled = hasRepeat,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (repeatOption == "yearly" && hasRepeat) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (repeatOption == "yearly" && hasRepeat) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("repeat_yearly_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("Yearly", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // Custom Date Option Button
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            repeatOption = "custom_date"
                                            updateRepeatCalendar("custom_date", customRepeatDays)
                                        }
                                    },
                                    enabled = hasRepeat,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (repeatOption == "custom_date" && hasRepeat) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (repeatOption == "custom_date" && hasRepeat) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).testTag("repeat_custom_date_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("Custom Date", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            // If Custom Days is selected, prompt user on the next line for number of days
                            if (repeatOption == "custom_days" && hasRepeat) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedTextField(
                                        value = customRepeatDaysText,
                                        onValueChange = { input ->
                                            val filtered = input.filter { it.isDigit() }
                                            customRepeatDaysText = filtered
                                            val parsed = filtered.toIntOrNull()
                                            if (parsed != null && parsed > 0) {
                                                customRepeatDays = parsed
                                                updateRepeatCalendar("custom_days", parsed)
                                            }
                                        },
                                        label = { Text("Repeat task after how many days?") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                        ),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("custom_repeat_days_input"),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    Text(
                                        text = "days",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            // If Custom Date is selected, provide the full Date Picker Button
                            if (repeatOption == "custom_date" && hasRepeat) {
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            DatePickerDialog(
                                                context,
                                                { _, year, month, day ->
                                                    repeatCalendar.set(Calendar.YEAR, year)
                                                    repeatCalendar.set(Calendar.MONTH, month)
                                                    repeatCalendar.set(Calendar.DAY_OF_MONTH, day)
                                                    val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                                                    repeatDateStr = sdf.format(repeatCalendar.time)
                                                },
                                                repeatCalendar.get(Calendar.YEAR),
                                                repeatCalendar.get(Calendar.MONTH),
                                                repeatCalendar.get(Calendar.DAY_OF_MONTH)
                                            ).show()
                                        }
                                    },
                                    enabled = hasRepeat,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("repeat_date_btn")
                                ) {
                                    Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(repeatDateStr, fontSize = 12.sp, maxLines = 1)
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        if (hasRepeat) {
                                            TimePickerDialog(
                                                context,
                                                { _, hour, minute ->
                                                    repeatCalendar.set(Calendar.HOUR_OF_DAY, hour)
                                                    repeatCalendar.set(Calendar.MINUTE, minute)
                                                    repeatCalendar.set(Calendar.SECOND, 0)
                                                    repeatCalendar.set(Calendar.MILLISECOND, 0)
                                                    val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
                                                    repeatTimeStr = sdf.format(repeatCalendar.time)
                                                    repeatIsPm = (hour >= 12)
                                                },
                                                repeatCalendar.get(Calendar.HOUR_OF_DAY),
                                                repeatCalendar.get(Calendar.MINUTE),
                                                false
                                            ).show()
                                        }
                                    },
                                    enabled = hasRepeat,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier.weight(1f).testTag("repeat_time_btn")
                                ) {
                                    Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(repeatTimeStr, fontSize = 12.sp, maxLines = 1)
                                }

                                // Repeat AM/PM dial selector
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                        .padding(2.dp),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    listOf("AM", "PM").forEach { label ->
                                        val isLabelPm = (label == "PM")
                                        val isSelected = (repeatIsPm == isLabelPm)
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxHeight()
                                                .background(
                                                    if (isSelected) {
                                                        if (hasRepeat) MaterialTheme.colorScheme.primary 
                                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                                    } else Color.Transparent,
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .clickable(enabled = hasRepeat) {
                                                    repeatIsPm = isLabelPm
                                                    val currentHour12 = repeatCalendar.get(Calendar.HOUR)
                                                    val currentMinute = repeatCalendar.get(Calendar.MINUTE)
                                                    if (isLabelPm) {
                                                        repeatCalendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 12 else currentHour12 + 12)
                                                    } else {
                                                        repeatCalendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 0 else currentHour12)
                                                    }
                                                    repeatCalendar.set(Calendar.MINUTE, currentMinute)
                                                }
                                                .padding(vertical = 4.dp)
                                                .testTag("repeat_ampm_${label.lowercase()}_btn")
                                        ) {
                                            Text(
                                                text = label,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSelected) {
                                                    if (hasRepeat) MaterialTheme.colorScheme.onPrimary 
                                                    else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)
                                                } else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("Audible Alarm & Alert", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Loud notification of deadline", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(
                            onClick = {
                                val defaultAlertTime = (calendar.timeInMillis - (60 * 60 * 1000L)).coerceAtLeast(System.currentTimeMillis())
                                alertTimes = alertTimes + defaultAlertTime
                                editingAlertIndex = alertTimes.size - 1
                            },
                            modifier = Modifier.testTag("add_alert_dial_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add alert dial",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }

                if (alertTimes.isEmpty()) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "No alerts configured. Tap '+' above to add an audible alarm.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    alertTimes.forEachIndexed { idx, timestamp ->
                        item {
                            val alertCal = remember(timestamp) {
                                Calendar.getInstance().apply {
                                    timeInMillis = timestamp
                                }
                            }
                            val sdfDate = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
                            val sdfTime = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

                            val relativeDesc = remember(timestamp, calendar.timeInMillis) {
                                val diffMs = calendar.timeInMillis - timestamp
                                when {
                                    diffMs == 0L -> "At deadline"
                                    diffMs > 0 -> {
                                        val minutes = diffMs / (60 * 1000L)
                                        val hours = diffMs / (60 * 60 * 1000L)
                                        val days = diffMs / (24 * 60 * 60 * 1000L)
                                        when {
                                            days >= 1 && diffMs % (24 * 60 * 60 * 1000L) == 0L -> if (days == 1L) "1 day before deadline" else "$days days before deadline"
                                            hours >= 1 && diffMs % (60 * 60 * 1000L) == 0L -> if (hours == 1L) "1 hour before deadline" else "$hours hours before deadline"
                                            hours >= 1 -> "$hours hrs before deadline"
                                            minutes > 0 -> "$minutes mins before deadline"
                                            else -> "Just before deadline"
                                        }
                                    }
                                    else -> "After deadline"
                                }
                            }

                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                                    .clickable { editingAlertIndex = idx }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(36.dp)
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Notifications,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                text = "${sdfDate.format(alertCal.time)} • ${sdfTime.format(alertCal.time)}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = relativeDesc,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = { editingAlertIndex = idx },
                                            modifier = Modifier.testTag("edit_alert_${idx}_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Edit,
                                                contentDescription = "Edit alert",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                alertTimes = alertTimes.filterIndexed { i, _ -> i != idx }
                                            },
                                            modifier = Modifier.testTag("delete_alert_${idx}_btn")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete alarm/alert dial",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (showErrorMsg) {
                    item {
                        Text(
                            text = "Please enter an assignment name.",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank()) {
                        showErrorMsg = true
                    } else {
                        val alertTimesStr = alertTimes.sorted().joinToString(",")
                        val hasAlarmComputed = alertTimes.isNotEmpty()
                        val earliestAlert = alertTimes.minOrNull()
                        val computedAlarmMinutes = if (earliestAlert != null) {
                            val diffMs = calendar.timeInMillis - earliestAlert
                            val diffMinutes = (diffMs / (60L * 1000L)).toInt()
                            diffMinutes.coerceAtLeast(0)
                        } else {
                            0
                        }
                        onSave(
                            name,
                            description,
                            calendar.timeInMillis,
                            hasAlarmComputed,
                            computedAlarmMinutes,
                            priority,
                            alertTimesStr,
                            hasRepeat,
                            repeatCalendar.timeInMillis
                        )
                    }
                }
            ) {
                Text(if (assignment == null) "Create" else "Save Changes")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        shape = RoundedCornerShape(20.dp)
    )

    val currentAlertIndex = editingAlertIndex
    if (currentAlertIndex != null && currentAlertIndex in alertTimes.indices) {
        val targetAlertTimestamp = alertTimes[currentAlertIndex]
        AlertConfigDialog(
            initialTimestamp = targetAlertTimestamp,
            deadlineTimestamp = calendar.timeInMillis,
            onDismiss = { editingAlertIndex = null },
            onSave = { updatedTimestamp ->
                val newList = alertTimes.toMutableList()
                newList[currentAlertIndex] = updatedTimestamp
                alertTimes = newList
                editingAlertIndex = null
            },
            onDelete = {
                alertTimes = alertTimes.filterIndexed { i, _ -> i != currentAlertIndex }
                editingAlertIndex = null
            }
        )
    }
}

@Composable
fun AlertConfigDialog(
    initialTimestamp: Long,
    deadlineTimestamp: Long,
    onDismiss: () -> Unit,
    onSave: (Long) -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var isAudibleAlert by remember { mutableStateOf(true) }

    val alertCalendar = remember {
        Calendar.getInstance().apply {
            timeInMillis = initialTimestamp
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    var alertDateStr by remember {
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        mutableStateOf(sdf.format(alertCalendar.time))
    }
    var alertTimeStr by remember {
        val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
        mutableStateOf(sdf.format(alertCalendar.time))
    }
    var alertIsPm by remember {
        mutableStateOf(alertCalendar.get(Calendar.AM_PM) == Calendar.PM)
    }

    // Determine initial alert mode option
    var alertOption by remember {
        val diffMs = deadlineTimestamp - initialTimestamp
        val option = when {
            diffMs == 0L -> "at_deadline"
            diffMs == 60 * 60 * 1000L -> "1_hour"
            diffMs == 24 * 60 * 60 * 1000L -> "1_day"
            diffMs > 0 && diffMs % (24 * 60 * 60 * 1000L) == 0L -> "custom_days"
            else -> "custom_date"
        }
        mutableStateOf(option)
    }

    var customAlertDays by remember {
        val diffMs = deadlineTimestamp - initialTimestamp
        val days = (diffMs / (24 * 60 * 60 * 1000L)).toInt()
        mutableStateOf(if (days > 0) days else 2)
    }
    var customAlertDaysText by remember {
        mutableStateOf(customAlertDays.toString())
    }

    var isTestingSound by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (isTestingSound) {
                AlarmPlayerManager.stopAlarm(context)
            }
        }
    }

    val updateAlertCalendar: (mode: String, days: Int) -> Unit = { mode, days ->
        val targetCal = Calendar.getInstance().apply {
            timeInMillis = deadlineTimestamp
        }
        when (mode) {
            "at_deadline" -> {
                // Same date and time as deadline
            }
            "1_hour" -> {
                targetCal.add(Calendar.HOUR_OF_DAY, -1)
            }
            "1_day" -> {
                targetCal.add(Calendar.DAY_OF_YEAR, -1)
            }
            "custom_days" -> {
                targetCal.add(Calendar.DAY_OF_YEAR, -days.coerceAtLeast(1))
            }
            "custom_date" -> {
                targetCal.timeInMillis = alertCalendar.timeInMillis
            }
        }
        if (mode != "at_deadline" && mode != "custom_date" && mode != "1_hour") {
            val curHour = alertCalendar.get(Calendar.HOUR_OF_DAY)
            val curMinute = alertCalendar.get(Calendar.MINUTE)
            targetCal.set(Calendar.HOUR_OF_DAY, curHour)
            targetCal.set(Calendar.MINUTE, curMinute)
        }
        targetCal.set(Calendar.SECOND, 0)
        targetCal.set(Calendar.MILLISECOND, 0)

        alertCalendar.timeInMillis = targetCal.timeInMillis
        val sdfD = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        val sdfT = SimpleDateFormat("hh:mm", Locale.getDefault())
        alertDateStr = sdfD.format(alertCalendar.time)
        alertTimeStr = sdfT.format(alertCalendar.time)
        alertIsPm = alertCalendar.get(Calendar.AM_PM) == Calendar.PM
    }

    AlertDialog(
        onDismissRequest = {
            if (isTestingSound) {
                AlarmPlayerManager.stopAlarm(context)
            }
            onDismiss()
        },
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Audible Alarm & Alert",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // Yes/No dial selector (identical to Repeat section)
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Audible Alarm",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        // Yes/No dial selector pills
                        Row(
                            modifier = Modifier
                                .width(120.dp)
                                .height(40.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                .padding(2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            listOf("Yes", "No").forEach { label ->
                                val isLabelYes = (label == "Yes")
                                val isSelected = (isAudibleAlert == isLabelYes)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(
                                            if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            RoundedCornerShape(6.dp)
                                        )
                                        .clickable {
                                            isAudibleAlert = isLabelYes
                                        }
                                        .padding(vertical = 4.dp)
                                        .testTag("alert_dialog_${label.lowercase()}_btn")
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Timing Mode Selector Buttons - Row 1: At Deadline & 1 Hour Before
                item {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (isAudibleAlert) 1f else 0.5f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // At Deadline Option Button
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        alertOption = "at_deadline"
                                        updateAlertCalendar("at_deadline", customAlertDays)
                                    }
                                },
                                enabled = isAudibleAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alertOption == "at_deadline" && isAudibleAlert) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alertOption == "at_deadline" && isAudibleAlert) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("alert_preset_at_deadline_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("At Deadline", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            // 1 Hour Before Option Button
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        alertOption = "1_hour"
                                        updateAlertCalendar("1_hour", customAlertDays)
                                    }
                                },
                                enabled = isAudibleAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alertOption == "1_hour" && isAudibleAlert) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alertOption == "1_hour" && isAudibleAlert) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("alert_preset_1hour_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("1 Hour Before", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Row 2: 1 Day Before & Custom Days
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // 1 Day Before Option Button
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        alertOption = "1_day"
                                        updateAlertCalendar("1_day", customAlertDays)
                                    }
                                },
                                enabled = isAudibleAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alertOption == "1_day" && isAudibleAlert) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alertOption == "1_day" && isAudibleAlert) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("alert_preset_1day_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("1 Day Before", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            // Custom Days Option Button
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        alertOption = "custom_days"
                                        updateAlertCalendar("custom_days", customAlertDays)
                                    }
                                },
                                enabled = isAudibleAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alertOption == "custom_days" && isAudibleAlert) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alertOption == "custom_days" && isAudibleAlert) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).testTag("alert_preset_custom_days_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("Custom Days", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Row 3: Custom Date Option Button
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        alertOption = "custom_date"
                                        updateAlertCalendar("custom_date", customAlertDays)
                                    }
                                },
                                enabled = isAudibleAlert,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alertOption == "custom_date" && isAudibleAlert) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alertOption == "custom_date" && isAudibleAlert) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    disabledContainerColor = Color(0xFFF3EDF7).copy(alpha = 0.5f),
                                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                ),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().testTag("alert_preset_custom_date_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("Custom Date & Time", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // If Custom Days is selected, prompt user on the next line for number of days
                        if (alertOption == "custom_days" && isAudibleAlert) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customAlertDaysText,
                                    onValueChange = { input ->
                                        val filtered = input.filter { it.isDigit() }
                                        customAlertDaysText = filtered
                                        val parsed = filtered.toIntOrNull()
                                        if (parsed != null && parsed > 0) {
                                            customAlertDays = parsed
                                            updateAlertCalendar("custom_days", parsed)
                                        }
                                    },
                                    label = { Text("Alert task how many days before?") },
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                        keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                    ),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("custom_alert_days_input"),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                Text(
                                    text = "days before",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Full Date Picker Button (visible for custom_date)
                        if (alertOption == "custom_date" && isAudibleAlert) {
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        DatePickerDialog(
                                            context,
                                            { _, year, month, day ->
                                                alertCalendar.set(Calendar.YEAR, year)
                                                alertCalendar.set(Calendar.MONTH, month)
                                                alertCalendar.set(Calendar.DAY_OF_MONTH, day)
                                                val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
                                                alertDateStr = sdf.format(alertCalendar.time)
                                                alertOption = "custom_date"
                                            },
                                            alertCalendar.get(Calendar.YEAR),
                                            alertCalendar.get(Calendar.MONTH),
                                            alertCalendar.get(Calendar.DAY_OF_MONTH)
                                        ).show()
                                    }
                                },
                                enabled = isAudibleAlert,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("alert_window_date_btn")
                            ) {
                                Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(alertDateStr, fontSize = 12.sp, maxLines = 1)
                            }
                        }

                        // Time Picker and AM/PM dial selector (identical to Repeat section)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    if (isAudibleAlert) {
                                        TimePickerDialog(
                                            context,
                                            { _, hour, minute ->
                                                alertCalendar.set(Calendar.HOUR_OF_DAY, hour)
                                                alertCalendar.set(Calendar.MINUTE, minute)
                                                alertCalendar.set(Calendar.SECOND, 0)
                                                alertCalendar.set(Calendar.MILLISECOND, 0)
                                                val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
                                                alertTimeStr = sdf.format(alertCalendar.time)
                                                alertIsPm = (hour >= 12)
                                            },
                                            alertCalendar.get(Calendar.HOUR_OF_DAY),
                                            alertCalendar.get(Calendar.MINUTE),
                                            false
                                        ).show()
                                    }
                                },
                                enabled = isAudibleAlert,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                ),
                                modifier = Modifier.weight(1f).testTag("alert_window_time_btn")
                            ) {
                                Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(alertTimeStr, fontSize = 12.sp, maxLines = 1)
                            }

                            // AM/PM dial selector
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                                    .padding(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                listOf("AM", "PM").forEach { label ->
                                    val isLabelPm = (label == "PM")
                                    val isSelected = (alertIsPm == isLabelPm)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .background(
                                                if (isSelected) {
                                                    if (isAudibleAlert) MaterialTheme.colorScheme.primary 
                                                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                                                } else Color.Transparent,
                                                RoundedCornerShape(6.dp)
                                            )
                                            .clickable(enabled = isAudibleAlert) {
                                                alertIsPm = isLabelPm
                                                val currentHour12 = alertCalendar.get(Calendar.HOUR)
                                                val currentMinute = alertCalendar.get(Calendar.MINUTE)
                                                if (isLabelPm) {
                                                    alertCalendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 12 else currentHour12 + 12)
                                                } else {
                                                    alertCalendar.set(Calendar.HOUR_OF_DAY, if (currentHour12 == 12 || currentHour12 == 0) 0 else currentHour12)
                                                }
                                                alertCalendar.set(Calendar.MINUTE, currentMinute)
                                                val sdf = SimpleDateFormat("hh:mm", Locale.getDefault())
                                                alertTimeStr = sdf.format(alertCalendar.time)
                                            }
                                            .padding(vertical = 4.dp)
                                            .testTag("alert_window_ampm_${label.lowercase()}_btn")
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) {
                                                if (isAudibleAlert) MaterialTheme.colorScheme.onPrimary 
                                                else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.5f)
                                            } else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Summary / Relative info box
                item {
                    val fullSdf = remember { SimpleDateFormat("MMM d, yyyy 'at' hh:mm a", Locale.getDefault()) }
                    val diffMs = deadlineTimestamp - alertCalendar.timeInMillis
                    val relText = when {
                        diffMs == 0L -> "Exact deadline moment"
                        diffMs > 0 -> {
                            val mins = diffMs / (60 * 1000L)
                            val hrs = diffMs / (60 * 60 * 1000L)
                            val days = diffMs / (24 * 60 * 60 * 1000L)
                            when {
                                days >= 1 && diffMs % (24 * 60 * 60 * 1000L) == 0L -> "$days day(s) before deadline"
                                hrs >= 1 && diffMs % (60 * 60 * 1000L) == 0L -> "$hrs hour(s) before deadline"
                                hrs >= 1 -> "$hrs hr(s) before deadline"
                                mins > 0 -> "$mins minute(s) before deadline"
                                else -> "Moments before deadline"
                            }
                        }
                        else -> "After deadline"
                    }

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(
                                    imageVector = Icons.Default.Notifications,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Alert set for: ${fullSdf.format(alertCalendar.time)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Timing: $relText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // Audible Tone Tester
                item {
                    OutlinedButton(
                        onClick = {
                            if (isTestingSound) {
                                AlarmPlayerManager.stopAlarm(context)
                                isTestingSound = false
                            } else {
                                isTestingSound = true
                                AlarmPlayerManager.startAlarm(
                                    context = context,
                                    toneUriString = null,
                                    alarmVolume = 1.0f,
                                    durationSeconds = 4,
                                    alarmMode = "alarm"
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("alert_test_sound_btn"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    ) {
                        Icon(
                            imageVector = if (isTestingSound) Icons.Default.Close else Icons.Default.Notifications,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isTestingSound) "Stop Alarm Test" else "Test Loud Alert Sound",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isTestingSound) {
                        AlarmPlayerManager.stopAlarm(context)
                    }
                    if (isAudibleAlert) {
                        onSave(alertCalendar.timeInMillis)
                    } else {
                        onDelete()
                    }
                },
                modifier = Modifier.testTag("alert_dialog_save_btn")
            ) {
                Text("Apply Alert")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        if (isTestingSound) {
                            AlarmPlayerManager.stopAlarm(context)
                        }
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("alert_dialog_delete_btn")
                ) {
                    Text("Delete")
                }
                TextButton(
                    onClick = {
                        if (isTestingSound) {
                            AlarmPlayerManager.stopAlarm(context)
                        }
                        onDismiss()
                    }
                ) {
                    Text("Cancel")
                }
            }
        },
        shape = RoundedCornerShape(20.dp)
    )
}

@Composable
fun EmptyStateView(
    isSearch: Boolean,
    isPendingTab: Boolean,
    onAddNewClick: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(100.dp)
                    .background(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (isSearch) Icons.Default.Info else if (isPendingTab) Icons.Default.Info else Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            Text(
                text = if (isSearch) "No assignments match search" else if (isPendingTab) "No pending assignments!" else "No completed assignments yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = if (isSearch) "Try searching for a different keyword." else if (isPendingTab) "Press the button below to schedule your first upcoming study or work assignment." else "Finishing outstanding tasks automatically moves them here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            
            if (isPendingTab && !isSearch) {
                Spacer(modifier = Modifier.height(20.dp))
                Button(
                    onClick = onAddNewClick,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Assignment", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

fun formatDeadline(timestamp: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = timestamp }
    
    val sdfTime = SimpleDateFormat("HH:mm", Locale.getDefault())
    val sdfDate = SimpleDateFormat("MMM d, yyyy 'at' HH:mm", Locale.getDefault())
    
    return when {
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR) -> {
            "Today at ${sdfTime.format(target.time)}"
        }
        now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) + 1 == target.get(Calendar.DAY_OF_YEAR) -> {
            "Tomorrow at ${sdfTime.format(target.time)}"
        }
        else -> {
            sdfDate.format(target.time)
        }
    }
}

fun formatAlarmTrigger(minutes: Int): String {
    return when (minutes) {
        0 -> "At deadline"
        60 -> "1h prior"
        180 -> "3h prior"
        360 -> "6h prior"
        else -> "${minutes}m prior"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    alarmVolume: Float,
    onAlarmVolumeChange: (Float) -> Unit,
    alarmBuzzDuration: Int,
    onAlarmBuzzDurationChange: (Int) -> Unit,
    alarmToneUriStr: String?,
    onAlarmToneUriChange: (String?) -> Unit,
    alarmMode: String,
    onAlarmModeChange: (String) -> Unit,
    autoDeleteEnabled: Boolean,
    onAutoDeleteEnabledChange: (Boolean) -> Unit,
    autoDeleteDays: Int,
    onAutoDeleteDaysChange: (Int) -> Unit,
    widgetTheme: String,
    onWidgetThemeChange: (String) -> Unit,
    widgetOpacity: Int,
    onWidgetOpacityChange: (Int) -> Unit
) {
    if (!isOpen) return

    val context = LocalContext.current

    // Audio file picker launcher
    val audioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            onAlarmToneUriChange(uri.toString())
        }
    }

    // Permission launcher for accessing audio files
    val targetAudioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                targetAudioPermission
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasAudioPermission = isGranted
        if (isGranted) {
            audioLauncher.launch("audio/*")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_app_logo),
                    contentDescription = "Application Logo",
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
                Text(
                    text = "Application Settings",
                    fontWeight = FontWeight.Black,
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
            ) {
                // Feature 1: Mode conversion (theme switcher)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "1. MODE CONVERSION (THEME)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val modes = listOf("system", "light", "dark")
                            val labels = listOf("System", "Light", "Dark")
                            modes.forEachIndexed { idx, m ->
                                val isSelected = themeMode == m
                                Button(
                                    onClick = { onThemeModeChange(m) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("theme_btn_$m"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text(labels[idx], fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Feature 2: Volume button for alarm
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "2. ALARM PLAYBACK VOLUME",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "${(alarmVolume * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = alarmVolume,
                            onValueChange = { onAlarmVolumeChange(it) },
                            valueRange = 0f..1f,
                            modifier = Modifier.testTag("volume_slider")
                        )
                    }
                }

                // Feature 3: Time for the alarm (how much time the alarm tone will buzz)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "3. BUZZ DURATION TIME",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$alarmBuzzDuration seconds",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Slider(
                            value = alarmBuzzDuration.toFloat(),
                            onValueChange = { onAlarmBuzzDurationChange(it.toInt()) },
                            valueRange = 5f..60f,
                            steps = 10,
                            modifier = Modifier.testTag("buzz_time_slider")
                        )
                    }
                }

                // Feature 4: Alarm Mode Selection
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "4. ALARM TONE",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            // Vibration Mode Button
                            Button(
                                onClick = { onAlarmModeChange("vibration") },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alarmMode == "vibration") MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alarmMode == "vibration") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("vibration_mode_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("Vibration", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            // Alarm Mode Button
                            Button(
                                onClick = { onAlarmModeChange("alarm") },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alarmMode == "alarm") MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alarmMode == "alarm") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("alarm_mode_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("Alarm Mode", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }

                            // Custom Tone Mode Button
                            Button(
                                onClick = {
                                    onAlarmModeChange("custom")
                                    if (hasAudioPermission) {
                                        audioLauncher.launch("audio/*")
                                    } else {
                                        audioPermissionLauncher.launch(targetAudioPermission)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alarmMode == "custom") MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                    contentColor = if (alarmMode == "custom") MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("custom_mode_btn"),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                            ) {
                                Text("Custom Tone", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        if (alarmMode == "custom" && !alarmToneUriStr.isNullOrBlank()) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Selected: ${getAudioFileName(context, alarmToneUriStr)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onAlarmToneUriChange(null) },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear selected tone",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Feature 5: Auto-delete completed tasks
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "5. AUTO-DELETE COMPLETED",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Switch(
                                checked = autoDeleteEnabled,
                                onCheckedChange = onAutoDeleteEnabledChange,
                                modifier = Modifier.testTag("auto_delete_switch")
                            )
                        }

                        if (autoDeleteEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                // 30 Days Button
                                Button(
                                    onClick = { onAutoDeleteDaysChange(30) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (autoDeleteDays == 30) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (autoDeleteDays == 30) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("delete_30_days_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("30 Days", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // 60 Days Button
                                Button(
                                    onClick = { onAutoDeleteDaysChange(60) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (autoDeleteDays == 60) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (autoDeleteDays == 60) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("delete_60_days_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("60 Days", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // Custom Button
                                val isCustom = autoDeleteDays != 30 && autoDeleteDays != 60
                                Button(
                                    onClick = { onAutoDeleteDaysChange(45) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isCustom) MaterialTheme.colorScheme.primary else Color(0xFFF3EDF7),
                                        contentColor = if (isCustom) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("delete_custom_days_btn"),
                                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                                ) {
                                    Text("Custom", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            val isCustom = autoDeleteDays != 30 && autoDeleteDays != 60
                            if (isCustom) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    var customInputText by remember { mutableStateOf(autoDeleteDays.toString()) }
                                    OutlinedTextField(
                                        value = customInputText,
                                        onValueChange = { newValue ->
                                            val filtered = newValue.filter { it.isDigit() }
                                            customInputText = filtered
                                            val parsed = filtered.toIntOrNull()
                                            if (parsed != null && parsed > 0) {
                                                onAutoDeleteDaysChange(parsed)
                                            }
                                        },
                                        label = { Text("How many days?") },
                                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
                                        ),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f).testTag("custom_days_input"),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    Text(
                                        text = "days old",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Feature 6: Widget Theme (Default / Transparent with opacity presets & live preview)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_widget_theme_label),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            val widgetThemes = listOf(
                                AssignmentWidgetProvider.THEME_DEFAULT to stringResource(R.string.widget_theme_default),
                                AssignmentWidgetProvider.THEME_TRANSPARENT to stringResource(R.string.widget_theme_transparent)
                            )
                            widgetThemes.forEach { (themeKey, themeLabel) ->
                                val isSelected = widgetTheme == themeKey
                                Button(
                                    onClick = { onWidgetThemeChange(themeKey) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                        contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("widget_theme_btn_$themeKey"),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                                ) {
                                    Text(themeLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (widgetTheme == AssignmentWidgetProvider.THEME_TRANSPARENT) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(R.string.widget_opacity_label),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "$widgetOpacity%",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val presets = listOf(
                                        0 to stringResource(R.string.widget_opacity_clear),
                                        25 to stringResource(R.string.widget_opacity_light),
                                        50 to stringResource(R.string.widget_opacity_frosted),
                                        75 to stringResource(R.string.widget_opacity_smoked)
                                    )
                                    presets.forEach { (value, label) ->
                                        val isSelected = when (value) {
                                            0 -> widgetOpacity < 15
                                            25 -> widgetOpacity in 15..39
                                            50 -> widgetOpacity in 40..64
                                            else -> widgetOpacity >= 65
                                        }
                                        Button(
                                            onClick = { onWidgetOpacityChange(value) },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                            ),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("widget_opacity_btn_$value"),
                                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 6.dp)
                                        ) {
                                            Text(label, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }

                        // Live Widget Preview over wallpaper-style gradient backdrop
                        val isTransparent = widgetTheme == AssignmentWidgetProvider.THEME_TRANSPARENT
                        val previewBgColor = if (isTransparent) {
                            when {
                                widgetOpacity < 15 -> Color(0x00000000)
                                widgetOpacity < 40 -> Color(0x400F1722)
                                widgetOpacity < 65 -> Color(0x800F1722)
                                else -> Color(0xBF0F1722)
                            }
                        } else {
                            Color(0xFF1E2A38)
                        }
                        val previewBorderColor = if (isTransparent) {
                            if (widgetOpacity < 15) Color(0x66FFFFFF) else Color(0x80FFFFFF)
                        } else {
                            Color(0xFF2C3A4E)
                        }
                        val previewShadow = Shadow(
                            color = Color(0x99000000),
                            offset = Offset(0f, 1f),
                            blurRadius = 3f
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.widget_preview_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                letterSpacing = 1.sp
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color(0xFF6A4C93),
                                                Color(0xFF3E7CB1),
                                                Color(0xFF4FB0C6),
                                                Color(0xFFF3A712)
                                            )
                                        )
                                    )
                                    .padding(12.dp)
                                    .testTag("widget_theme_preview")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(previewBgColor)
                                        .border(1.dp, previewBorderColor, RoundedCornerShape(14.dp))
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.img_app_logo),
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(RoundedCornerShape(3.dp))
                                            )
                                            Text(
                                                text = stringResource(R.string.widget_preview_title),
                                                style = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    shadow = previewShadow
                                                )
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.widget_preview_pending),
                                            style = TextStyle(
                                                color = Color(0xFF80DEEA),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                shadow = previewShadow
                                            )
                                        )
                                    }

                                    // Mini progress bar
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(4.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isTransparent) Color(0x4DFFFFFF) else Color(0x33FFFFFF)
                                                )
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.6f)
                                                    .fillMaxHeight()
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF80DEEA))
                                            )
                                        }
                                        Text(
                                            text = "60%",
                                            style = TextStyle(
                                                color = Color(0xFF80DEEA),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                shadow = previewShadow
                                            )
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .background(
                                                if (isTransparent) Color(0x38FFFFFF) else Color(0x15FFFFFF)
                                            )
                                    )

                                    // Mini sample task row
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(14.dp)
                                                .border(1.5.dp, Color(0xFFCFD8DC), CircleShape)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.widget_preview_sample_task),
                                                style = TextStyle(
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    shadow = previewShadow
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = stringResource(R.string.widget_preview_sample_date),
                                                style = TextStyle(
                                                    color = Color(0xFFCFD8DC),
                                                    fontSize = 9.sp,
                                                    shadow = previewShadow
                                                )
                                            )
                                        }
                                        Text(
                                            text = stringResource(R.string.widget_preview_sample_priority),
                                            style = TextStyle(
                                                color = Color(0xFFFF5252),
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                shadow = previewShadow
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("settings_ok_btn")
            ) {
                Text("Done", fontWeight = FontWeight.Black)
            }
        },
        shape = RoundedCornerShape(24.dp)
    )
}

fun getAudioFileName(context: android.content.Context, uriString: String?): String {
    if (uriString.isNullOrBlank()) return "Default System Alarm"
    val uri = uriString.toUri()
    var name = "Custom Audio Track"
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1 && cursor.moveToFirst()) {
                name = cursor.getString(nameIndex)
            }
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }
    return name
}

@Composable
fun WeeklyTaskDonutChart(
    pending: Int,
    inProgress: Int,
    completed: Int,
    modifier: Modifier = Modifier
) {
    val total = pending + inProgress + completed
    if (total == 0) {
        Canvas(modifier = modifier) {
            drawCircle(
                color = Color.LightGray.copy(alpha = 0.2f),
                radius = size.minDimension / 2,
                style = Stroke(width = 10.dp.toPx())
            )
        }
        return
    }

    val pendingAngle = (pending.toFloat() / total) * 360f
    val inProgressAngle = (inProgress.toFloat() / total) * 360f
    val completedAngle = (completed.toFloat() / total) * 360f

    Canvas(modifier = modifier) {
        val strokeWidth = 10.dp.toPx()
        val diameter = size.minDimension - strokeWidth
        val topLeftX = (size.width - diameter) / 2
        val topLeftY = (size.height - diameter) / 2
        val rectSize = Size(diameter, diameter)

        var startAngle = -90f

        // Draw Completed (Green)
        if (completedAngle > 0f) {
            drawArc(
                color = Color(0xFF4CAF50),
                startAngle = startAngle,
                sweepAngle = completedAngle,
                useCenter = false,
                topLeft = Offset(topLeftX, topLeftY),
                size = rectSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            startAngle += completedAngle
        }

        // Draw In Progress (Orange)
        if (inProgressAngle > 0f) {
            drawArc(
                color = Color(0xFFFF9800),
                startAngle = startAngle,
                sweepAngle = inProgressAngle,
                useCenter = false,
                topLeft = Offset(topLeftX, topLeftY),
                size = rectSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
            startAngle += inProgressAngle
        }

        // Draw Pending (Blue)
        if (pendingAngle > 0f) {
            drawArc(
                color = Color(0xFF2196F3),
                startAngle = startAngle,
                sweepAngle = pendingAngle,
                useCenter = false,
                topLeft = Offset(topLeftX, topLeftY),
                size = rectSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun WeeklyMetricRow(
    label: String,
    count: Int,
    color: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = count.toString(),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
