package com.rahmanilab.yamora.ui.settings

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import com.rahmanilab.yamora.ui.theme.paletteColors
import com.rahmanilab.yamora.data.preferences.model.SurfaceMode
import com.rahmanilab.yamora.data.preferences.model.BrandPalette
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rahmanilab.yamora.domain.model.AiProvider
import com.rahmanilab.yamora.domain.model.DictionarySource
import com.rahmanilab.yamora.domain.model.Language
import com.rahmanilab.yamora.domain.model.QuickLookupMode
import com.rahmanilab.yamora.domain.model.WorkspaceMode
import com.rahmanilab.yamora.domain.practice.PracticeStyle
import com.rahmanilab.yamora.ui.LocalWorkspaceMode
import com.rahmanilab.yamora.domain.practice.WritingPrompt
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rahmanilab.yamora.BuildConfig
import com.rahmanilab.yamora.R
import com.rahmanilab.yamora.data.backup.BackupFileNames
import com.rahmanilab.yamora.ui.components.YamoraBrandLockup
import com.rahmanilab.yamora.ui.backup.BundleImportViewModel
import com.rahmanilab.yamora.ui.backup.ImportPreviewDialog
import com.rahmanilab.yamora.data.preferences.model.SchedulerType
import com.rahmanilab.yamora.data.preferences.model.ThemeMode
import com.rahmanilab.yamora.data.preferences.model.TtsAccent
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenWorkspace: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenSelectiveExport: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    val aiProvider by viewModel.aiProvider.collectAsStateWithLifecycle()
    val hasApiKey by viewModel.hasApiKey.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    var apiKeyInput by remember { mutableStateOf("") }
    val practiceStyles by viewModel.practiceStyles.collectAsStateWithLifecycle()
    val activeStyleId by viewModel.activePracticeStyleId.collectAsStateWithLifecycle()
    val targetLanguage by viewModel.activeTargetLanguage.collectAsStateWithLifecycle()
    val studyDecks by viewModel.studyDecks.collectAsStateWithLifecycle()
    val dictionarySource by viewModel.dictionarySource.collectAsStateWithLifecycle()
    val dictionaryReady by viewModel.dictionaryReady.collectAsStateWithLifecycle()
    var dictKeyInput by remember { mutableStateOf("") }
    var editingStyle by remember { mutableStateOf<PracticeStyle?>(null) }
    var creatingStyle by remember { mutableStateOf(false) }
    val aiModel by viewModel.aiModel.collectAsStateWithLifecycle()
    val aiFallback by viewModel.aiFallback.collectAsStateWithLifecycle()
    val hasFallbackKey by viewModel.hasFallbackKey.collectAsStateWithLifecycle()
    val cacheCount by viewModel.dictionaryCacheCount.collectAsStateWithLifecycle()
    var fallbackKeyInput by remember { mutableStateOf("") }
    val aiEnabled by viewModel.aiEnabled.collectAsStateWithLifecycle()
    val offlineModels by viewModel.offlineModels.collectAsStateWithLifecycle()
    val openRouterFree by viewModel.openRouterFreeModels.collectAsStateWithLifecycle()
    val quickLookupMode by viewModel.quickLookupMode.collectAsStateWithLifecycle()
    val quickLookupOk by viewModel.quickLookupOk.collectAsStateWithLifecycle()
    val writingPrompts by viewModel.writingPrompts.collectAsStateWithLifecycle()
    val activeWritingPromptId by viewModel.activeWritingPromptId.collectAsStateWithLifecycle()
    var editingPrompt by remember { mutableStateOf<WritingPrompt?>(null) }
    var creatingPrompt by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // General (non-language) workspaces hide pronunciation, practice styles and writing prompts.
    val languageMode = LocalWorkspaceMode.current == WorkspaceMode.LANGUAGE

    var showTimePicker by remember { mutableStateOf(false) }

    // Single-open accordion: every card below Workspace starts collapsed.
    var expandedSectionId by rememberSaveable { mutableStateOf<String?>(null) }
    val toggleSection: (String) -> Unit = { id ->
        expandedSectionId = if (expandedSectionId == id) null else id
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.setReminderEnabled(true)
    }

    fun toggleReminder(enabled: Boolean) {
        if (!enabled) {
            viewModel.setReminderEnabled(false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setReminderEnabled(true)
        }
    }

    val resolver = context.contentResolver
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingRestore by remember { mutableStateOf<Uri?>(null) }
    val pendingEmptyRestore by viewModel.pendingEmptyRestore.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val exportCardsJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportCards(resolver, uri, asJson = true) }
    val exportCardsCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) viewModel.exportCards(resolver, uri, asJson = false) }
    val exportBackupFile = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportBackup(resolver, uri) }
    val importCardsFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importCards(resolver, uri) }
    val importAnkiFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importAnki(resolver, uri) }
    val importViewModel: BundleImportViewModel = viewModel(factory = BundleImportViewModel.Factory)
    val pickBundleFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) importViewModel.load(resolver, uri) }
    LaunchedEffect(importViewModel) {
        importViewModel.messages.collect { snackbarHostState.showSnackbar(it.resolve(context)) }
    }
    ImportPreviewDialog(importViewModel)
    val restoreBackupFile = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) pendingRestore = uri }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_settings)) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SettingsSection(stringResource(R.string.settings_workspace)) {
                OutlinedButton(onClick = onOpenWorkspace, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.workspace_title))
                }
                OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.settings_help_guide))
                }
            }

            CollapsibleSection(
                id = "appearance",
                title = stringResource(R.string.settings_appearance),
                summary = stringResource(
                    when (settings.themeMode) {
                        ThemeMode.SYSTEM -> R.string.theme_system
                        ThemeMode.LIGHT -> R.string.theme_light
                        ThemeMode.DARK -> R.string.theme_dark
                    }
                ),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.bodyMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = settings.themeMode == mode,
                            onClick = { viewModel.setTheme(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index, ThemeMode.entries.size)
                        ) {
                            Text(
                                stringResource(
                                    when (mode) {
                                        ThemeMode.SYSTEM -> R.string.theme_system
                                        ThemeMode.LIGHT -> R.string.theme_light
                                        ThemeMode.DARK -> R.string.theme_dark
                                    }
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }

                Text(stringResource(R.string.settings_palette), style = MaterialTheme.typography.bodyMedium)
                BrandPalette.entries.forEach { palette ->
                    PaletteRow(
                        palette = palette,
                        selected = settings.brandPalette == palette,
                        onSelect = { viewModel.setBrandPalette(palette) }
                    )
                }

                Text(stringResource(R.string.settings_surface), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.settings_surface_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SurfaceMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.setSurfaceMode(mode) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = settings.surfaceMode == mode, onClick = { viewModel.setSurfaceMode(mode) })
                        Text(stringResource(surfaceModeLabel(mode)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                LanguageDropdown()
            }

            if (languageMode) {
                CollapsibleSection(
                id = "pronunciation",
                title = stringResource(R.string.settings_pronunciation),
                summary = stringResource(R.string.settings_summary_pronunciation),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                    Text(
                        stringResource(R.string.settings_tts_language, targetLanguage.displayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // The US/UK accent choice only affects English playback.
                    if (targetLanguage == Language.ENGLISH) {
                        Text(stringResource(R.string.settings_accent), style = MaterialTheme.typography.bodyMedium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            TtsAccent.entries.forEachIndexed { index, accent ->
                                SegmentedButton(
                                    selected = settings.ttsAccent == accent,
                                    onClick = { viewModel.setAccent(accent) },
                                    shape = SegmentedButtonDefaults.itemShape(index, TtsAccent.entries.size)
                                ) { Text(accent.displayName) }
                            }
                        }
                    }

                    Text(
                        stringResource(R.string.settings_speech_rate, String.format(Locale.US, "%.2f", settings.speechRate)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(
                        value = settings.speechRate,
                        onValueChange = { viewModel.setSpeechRate(it) },
                        valueRange = 0.5f..1.5f,
                        steps = 9
                    )

                    VoiceDropdown(
                        voices = voices,
                        selected = settings.selectedVoice,
                        onSelect = viewModel::setVoice
                    )

                    SettingsSwitchRow(
                        label = stringResource(R.string.settings_autoplay),
                        checked = settings.autoPlayPronunciation,
                        onChange = viewModel::setAutoPlay
                    )

                    OutlinedButton(onClick = viewModel::testVoice) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
                        Text("  " + stringResource(R.string.settings_test_voice))
                    }
                }
            }

            CollapsibleSection(
                id = "study",
                title = stringResource(R.string.settings_study),
                summary = stringResource(R.string.settings_summary_study),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                if (languageMode) {
                    SettingsSwitchRow(
                        label = stringResource(R.string.settings_show_phonetic),
                        checked = settings.showPhonetic,
                        onChange = viewModel::setShowPhonetic
                    )
                }

                Text(stringResource(R.string.settings_new_per_day, settings.dailyNewLimit), style = MaterialTheme.typography.bodyMedium)
                Slider(
                    value = settings.dailyNewLimit.toFloat(),
                    onValueChange = { viewModel.setDailyNewLimit(it.toInt()) },
                    valueRange = 0f..50f,
                    steps = 9
                )

                Text(stringResource(R.string.settings_session_length), style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 5, 10, 20).forEach { minutes ->
                        val label = if (minutes == 0) stringResource(R.string.settings_session_unlimited)
                        else stringResource(R.string.settings_session_minutes, minutes)
                        FilterChip(
                            selected = settings.sessionLengthMinutes == minutes,
                            onClick = { viewModel.setSessionLength(minutes) },
                            label = { Text(label) }
                        )
                    }
                }

                Text(stringResource(R.string.settings_scheduling), style = MaterialTheme.typography.bodyMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SchedulerType.entries.forEachIndexed { index, type ->
                        SegmentedButton(
                            selected = settings.schedulerType == type,
                            onClick = { viewModel.setScheduler(type) },
                            shape = SegmentedButtonDefaults.itemShape(index, SchedulerType.entries.size)
                        ) { Text(type.label) }
                    }
                }
                Text(
                    text = stringResource(
                        if (settings.schedulerType == SchedulerType.FSRS) R.string.settings_scheduler_fsrs_desc
                        else R.string.settings_scheduler_sm2_desc
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            CollapsibleSection(
                id = "reminders",
                title = stringResource(R.string.settings_reminders),
                summary = stringResource(R.string.settings_summary_reminders),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_daily_reminder),
                    checked = settings.reminderEnabled,
                    onChange = { toggleReminder(it) }
                )
                if (settings.reminderEnabled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.settings_time), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        AssistChip(
                            onClick = { showTimePicker = true },
                            label = {
                                Text(String.format(Locale.US, "%02d:%02d", settings.reminderHour, settings.reminderMinute))
                            }
                        )
                    }
                }
            }

            CollapsibleSection(
                id = "dictionary",
                title = stringResource(R.string.settings_dictionary),
                summary = stringResource(R.string.settings_summary_dictionary),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(
                    stringResource(R.string.settings_dictionary_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DictionarySourceDropdown(
                    selected = dictionarySource,
                    onSelect = viewModel::setDictionarySource
                )
                Text(
                    dictionarySource.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Nudge when the study language isn't covered by any dictionary source.
                if (!dictionarySource.supports(targetLanguage.code)) {
                    Text(
                        stringResource(R.string.settings_dictionary_unsupported, targetLanguage.displayName),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (!dictionarySource.keyless) {
                    TextButton(onClick = { uriHandler.openUri(dictionarySource.keyPortalUrl) }) {
                        Text(stringResource(R.string.settings_ai_get_key, dictionarySource.displayName))
                    }
                    OutlinedTextField(
                        value = dictKeyInput,
                        onValueChange = { dictKeyInput = it },
                        label = { Text(stringResource(R.string.settings_dictionary_key)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.saveDictionaryKey(dictKeyInput); dictKeyInput = "" },
                            enabled = dictKeyInput.isNotBlank()
                        ) { Text(stringResource(R.string.settings_ai_save_key)) }
                        if (dictionaryReady) {
                            OutlinedButton(onClick = { viewModel.clearDictionaryKey() }) {
                                Text(stringResource(R.string.action_remove))
                            }
                        }
                    }
                    if (!dictionaryReady) {
                        Text(
                            stringResource(R.string.settings_dictionary_needs_key),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                Text(
                    stringResource(R.string.settings_dictionary_cache_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = viewModel::clearDictionaryCache,
                    enabled = cacheCount > 0,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        stringResource(R.string.settings_dictionary_cache_clear) +
                            " (" + stringResource(R.string.settings_dictionary_cache_count, cacheCount) + ")"
                    )
                }
            }

            CollapsibleSection(
                id = "study_decks",
                title = stringResource(R.string.settings_study_decks),
                summary = stringResource(R.string.settings_summary_study_decks),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                StudyDecksContent(tree = studyDecks, onToggle = viewModel::setDecksIncluded)
            }

            CollapsibleSection(
                id = "offline",
                title = stringResource(R.string.settings_offline_translation),
                summary = stringResource(R.string.settings_summary_offline),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(
                    stringResource(R.string.settings_offline_translation_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Language.entries.filter { viewModel.isOfflineSupported(it.code) }.forEach { language ->
                    val downloaded = language.code in offlineModels.downloaded
                    val busy = language.code in offlineModels.busy
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(language.displayName.substringBefore(" —"), style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(
                                    when {
                                        busy -> R.string.settings_offline_busy
                                        downloaded -> R.string.settings_offline_downloaded
                                        else -> R.string.settings_offline_not_downloaded
                                    }
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (downloaded) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (downloaded) {
                            TextButton(onClick = { viewModel.deleteOfflineModel(language.code) }, enabled = !busy) {
                                Text(stringResource(R.string.action_delete))
                            }
                        } else {
                            OutlinedButton(onClick = { viewModel.downloadOfflineModel(language.code) }, enabled = !busy) {
                                Text(stringResource(R.string.settings_offline_download))
                            }
                        }
                    }
                }
            }

            CollapsibleSection(
                id = "quick_lookup",
                title = stringResource(R.string.settings_quick_lookup),
                summary = stringResource(R.string.settings_summary_quick_lookup),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(
                    stringResource(R.string.settings_quick_lookup_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                QuickLookupOption(
                    selected = quickLookupMode == QuickLookupMode.IN_APP,
                    title = stringResource(R.string.settings_quick_lookup_in_app),
                    description = stringResource(R.string.settings_quick_lookup_in_app_desc),
                    onSelect = { viewModel.setQuickLookupMode(QuickLookupMode.IN_APP) }
                )
                QuickLookupOption(
                    selected = quickLookupMode == QuickLookupMode.SYSTEM_WIDE,
                    title = stringResource(R.string.settings_quick_lookup_system),
                    description = stringResource(R.string.settings_quick_lookup_system_desc),
                    onSelect = { viewModel.setQuickLookupMode(QuickLookupMode.SYSTEM_WIDE) }
                )
                // Confirms what the system actually did, instead of leaving the user guessing.
                if (quickLookupMode == QuickLookupMode.SYSTEM_WIDE) {
                    OutlinedButton(onClick = { context.startActivity(viewModel.quickLookupTestIntent()) }) {
                        Text(stringResource(R.string.settings_quick_lookup_test))
                    }
                    Text(
                        stringResource(
                            if (quickLookupOk) R.string.settings_quick_lookup_active
                            else R.string.settings_quick_lookup_failed
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (quickLookupOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            }

            CollapsibleSection(
                id = "ai",
                title = stringResource(R.string.settings_ai_autofill),
                summary = stringResource(R.string.settings_summary_ai),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(
                    stringResource(R.string.settings_ai_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Master switch: off = no cloud LLM call anywhere (Free Dictionary + on-device ML Kit only).
                SettingsSwitchRow(
                    label = stringResource(R.string.settings_ai_enabled),
                    checked = aiEnabled,
                    onChange = viewModel::setAiEnabled
                )
                Text(
                    stringResource(if (aiEnabled) R.string.settings_ai_enabled_desc else R.string.settings_ai_disabled_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (aiEnabled) {
                    AiProviderDropdown(selected = aiProvider, onSelect = viewModel::setAiProvider)
                    TextButton(onClick = { uriHandler.openUri(aiProvider.keyPortalUrl) }) {
                        Text(stringResource(R.string.settings_ai_get_key, aiProvider.displayName))
                    }
                    OutlinedTextField(
                        value = apiKeyInput,
                        onValueChange = { apiKeyInput = it },
                        label = { Text(stringResource(if (hasApiKey) R.string.settings_ai_replace_key else R.string.settings_ai_api_key)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.saveApiKey(apiKeyInput); apiKeyInput = "" },
                            enabled = apiKeyInput.isNotBlank()
                        ) { Text(stringResource(R.string.settings_ai_save_key)) }
                        if (hasApiKey) {
                            OutlinedButton(onClick = { viewModel.clearApiKey() }) { Text(stringResource(R.string.action_remove)) }
                        }
                    }
                    if (hasApiKey) {
                        Text(
                            stringResource(R.string.settings_ai_key_saved, aiProvider.displayName),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Model id: pick a preset or type any id, so a deprecated / rate-limited model never
                    // needs an app update.
                    AiModelEditor(
                        provider = aiProvider,
                        current = aiModel,
                        extraPresets = if (aiProvider == AiProvider.OPENROUTER) openRouterFree else emptyList(),
                        onRefreshFree = if (aiProvider == AiProvider.OPENROUTER) viewModel::refreshOpenRouterFreeModels else null,
                        onSave = viewModel::setAiModel,
                        onReset = viewModel::resetAiModel
                    )

                    // Optional fallback: used automatically when the main provider is rate-limited / fails.
                    OptionalProviderDropdown(
                        label = stringResource(R.string.settings_ai_fallback),
                        noneLabel = stringResource(R.string.settings_ai_fallback_none),
                        selected = aiFallback,
                        options = AiProvider.entries.filter { it != aiProvider },
                        onSelect = viewModel::setAiFallback
                    )
                    Text(
                        stringResource(R.string.settings_ai_fallback_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    aiFallback?.let { fallback ->
                        OutlinedTextField(
                            value = fallbackKeyInput,
                            onValueChange = { fallbackKeyInput = it },
                            label = { Text(stringResource(R.string.settings_ai_fallback_key_label, fallback.displayName)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.saveFallbackKey(fallbackKeyInput); fallbackKeyInput = "" },
                                enabled = fallbackKeyInput.isNotBlank()
                            ) { Text(stringResource(R.string.settings_ai_save_key)) }
                            if (hasFallbackKey) {
                                OutlinedButton(onClick = { viewModel.clearFallbackKey() }) {
                                    Text(stringResource(R.string.action_remove))
                                }
                            }
                        }
                        if (hasFallbackKey) {
                            Text(
                                stringResource(R.string.settings_ai_fallback_key_saved, fallback.displayName),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (languageMode) {
                CollapsibleSection(
                id = "practice_styles",
                title = stringResource(R.string.settings_practice_styles),
                summary = stringResource(R.string.settings_summary_practice_styles),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                    Text(
                        stringResource(R.string.settings_practice_styles_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    practiceStyles.forEach { style ->
                        PracticeStyleRow(
                            style = style,
                            selected = style.id == activeStyleId,
                            onSelect = { viewModel.setActivePracticeStyle(style.id) },
                            onEdit = { editingStyle = style },
                            onDelete = { viewModel.deletePracticeStyle(style.id) }
                        )
                    }
                    OutlinedButton(onClick = { creatingStyle = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_new_custom_style))
                    }
                }
            }

            if (languageMode) {
                CollapsibleSection(
                id = "writing_prompts",
                title = stringResource(R.string.settings_writing_prompts),
                summary = stringResource(R.string.settings_summary_writing_prompts),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                    Text(
                        stringResource(R.string.settings_writing_prompts_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    writingPrompts.forEach { prompt ->
                        WritingPromptRow(
                            prompt = prompt,
                            selected = prompt.id == activeWritingPromptId,
                            onSelect = { viewModel.setActiveWritingPrompt(prompt.id) },
                            onEdit = { editingPrompt = prompt },
                            onDelete = { viewModel.deleteWritingPrompt(prompt.id) }
                        )
                    }
                    OutlinedButton(onClick = { creatingPrompt = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_new_writing_prompt))
                    }
                }
            }

            CollapsibleSection(
                id = "data",
                title = stringResource(R.string.settings_data),
                summary = stringResource(R.string.settings_summary_data),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Text(stringResource(R.string.settings_cards), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(
                    onClick = { exportCardsJson.launch(BackupFileNames.CARDS_JSON) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_export_json)) }
                OutlinedButton(
                    onClick = { exportCardsCsv.launch(BackupFileNames.CARDS_CSV) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_export_csv)) }
                OutlinedButton(
                    onClick = { importCardsFile.launch(arrayOf("application/json", "text/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_import_cards)) }
                OutlinedButton(
                    onClick = { importAnkiFile.launch(arrayOf("text/*", "application/octet-stream")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_import_anki)) }

                HorizontalDivider()

                Text(stringResource(R.string.settings_selective_title), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(
                    onClick = onOpenSelectiveExport,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_selective_export)) }
                OutlinedButton(
                    onClick = { pickBundleFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_import_bundle)) }

                HorizontalDivider()

                Text(stringResource(R.string.settings_full_backup), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(
                    onClick = { exportBackupFile.launch(BackupFileNames.FULL_BACKUP) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_backup_all)) }
                OutlinedButton(
                    onClick = { restoreBackupFile.launch(arrayOf("application/json", "text/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.settings_restore_backup)) }
                Text(
                    stringResource(R.string.settings_backup_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            CollapsibleSection(
                id = "about",
                title = stringResource(R.string.settings_about),
                summary = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME),
                expandedId = expandedSectionId,
                onToggle = toggleSection
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    YamoraBrandLockup(width = 200.dp)
                }
                Text(stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.settings_about_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showTimePicker) {
        TimePickerDialog(
            initialHour = settings.reminderHour,
            initialMinute = settings.reminderMinute,
            onConfirm = { hour, minute ->
                viewModel.setReminderTime(hour, minute)
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false }
        )
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.settings_restore_title)) },
            text = { Text(stringResource(R.string.settings_restore_choice_message)) },
            // Merge is the safe, non-destructive default; replacing is the deliberate second option.
            confirmButton = {
                TextButton(onClick = {
                    viewModel.mergeBackup(resolver, uri)
                    pendingRestore = null
                }) { Text(stringResource(R.string.settings_restore_merge)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    viewModel.restoreBackup(resolver, uri)
                    pendingRestore = null
                }) { Text(stringResource(R.string.settings_restore_replace)) }
            }
        )
    }

    // A valid backup that holds no learning data: restoring it empties the database, so it needs its own explicit
    // confirmation. Cancel is the default; nothing has been changed yet.
    pendingEmptyRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissEmptyRestore() },
            title = { Text(stringResource(R.string.settings_restore_empty_title)) },
            text = { Text(stringResource(R.string.settings_restore_empty_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissEmptyRestore() }) { Text(stringResource(R.string.action_cancel)) }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.restoreBackup(resolver, uri, allowEmptyBackup = true) }) {
                    Text(stringResource(R.string.settings_restore_empty_confirm))
                }
            }
        )
    }

    if (creatingStyle) {
        PracticeStyleDialog(
            initial = null,
            onDismiss = { creatingStyle = false },
            onSave = {
                viewModel.savePracticeStyle(it)
                creatingStyle = false
            }
        )
    }

    if (creatingPrompt) {
        WritingPromptDialog(
            initial = null,
            onDismiss = { creatingPrompt = false },
            onSave = {
                viewModel.saveWritingPrompt(it)
                creatingPrompt = false
            }
        )
    }

    editingPrompt?.let { prompt ->
        WritingPromptDialog(
            initial = prompt,
            onDismiss = { editingPrompt = null },
            onSave = {
                viewModel.saveWritingPrompt(it)
                editingPrompt = null
            }
        )
    }

    editingStyle?.let { style ->
        PracticeStyleDialog(
            initial = style,
            onDismiss = { editingStyle = null },
            onSave = {
                viewModel.savePracticeStyle(it)
                editingStyle = null
            }
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

/**
 * An accordion card: the whole header row toggles it, a chevron rotates 180° when open, and the
 * collapsed card shows a one-line muted [summary]. Only one card is open at a time ([expandedId]).
 */
@Composable
private fun CollapsibleSection(
    id: String,
    title: String,
    summary: String,
    expandedId: String?,
    onToggle: (String) -> Unit,
    content: @Composable () -> Unit
) {
    val expanded = expandedId == id
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "sectionChevron")
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onToggle(id) }
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (!expanded) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                // A vertical chevron is symmetric, so it needs no RTL mirroring; the Row already
                // places it at the layout end.
                Icon(
                    imageVector = Icons.Filled.ExpandMore,
                    contentDescription = stringResource(if (expanded) R.string.action_collapse else R.string.action_expand),
                    modifier = Modifier.padding(horizontal = 8.dp).rotate(rotation),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private data class UiLanguage(val tag: String, val nativeName: String)

/** The 10 UI languages Yamora is translated into, shown by their native (autonym) names. */
private val uiLanguages = listOf(
    UiLanguage("en", "English"),
    UiLanguage("fa", "فارسی"),
    UiLanguage("de", "Deutsch"),
    UiLanguage("fr", "Français"),
    UiLanguage("es", "Español"),
    UiLanguage("zh", "中文"),
    UiLanguage("ja", "日本語"),
    UiLanguage("ko", "한국어"),
    UiLanguage("tr", "Türkçe"),
    UiLanguage("ar", "العربية")
)

/**
 * In-app UI language switcher. Applies the choice immediately via AppCompat per-app locales (which
 * recreates the activity and, on Android 13+, registers with the system per-app language setting);
 * "System default" clears the override.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageDropdown() {
    var expanded by remember { mutableStateOf(false) }
    val locales = AppCompatDelegate.getApplicationLocales()
    val currentTag = if (locales.size() == 0) null else locales.get(0)?.language
    val currentLabel = uiLanguages.firstOrNull { it.tag == currentTag }?.nativeName
        ?: stringResource(R.string.settings_language_system)

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.settings_language)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_language_system)) },
                onClick = {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
                    expanded = false
                }
            )
            uiLanguages.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.nativeName) },
                    onClick = {
                        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang.tag))
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun PracticeStyleRow(
    style: PracticeStyle,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${style.emoji} ${style.name}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                style.instructions,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
        }
        if (!style.builtIn) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}

@StringRes
private fun surfaceModeLabel(mode: SurfaceMode): Int = when (mode) {
    SurfaceMode.SYSTEM -> R.string.surface_system
    SurfaceMode.CLEAN_LIGHT -> R.string.surface_clean_light
    SurfaceMode.WARM_PAPER -> R.string.surface_warm_paper
    SurfaceMode.MATERIAL_DARK -> R.string.surface_material_dark
    SurfaceMode.AMOLED -> R.string.surface_amoled
}

/** A palette choice: its light & dark primary as swatches, the localized name and a radio button. */
@Composable
private fun PaletteRow(palette: BrandPalette, selected: Boolean, onSelect: () -> Unit) {
    val colors = paletteColors(palette)
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(end = 12.dp)) {
            listOf(colors.light.primary, colors.light.secondary, colors.dark.primary).forEach { c ->
                Box(Modifier.size(18.dp).background(c, CircleShape))
            }
        }
        Text(
            stringResource(
                when (palette) {
                    BrandPalette.INDIGO_SLATE -> R.string.palette_indigo_slate
                    BrandPalette.INDIGO -> R.string.palette_indigo
                    BrandPalette.TEAL -> R.string.palette_teal
                    BrandPalette.TERRACOTTA -> R.string.palette_terracotta
                    BrandPalette.INDIGO_MIST -> R.string.palette_indigo_mist
                }
            ),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun QuickLookupOption(
    selected: Boolean,
    title: String,
    description: String,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun WritingPromptRow(
    prompt: WritingPrompt,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "${prompt.emoji} ${prompt.name}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                prompt.instructions,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onEdit) {
            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_edit))
        }
        if (!prompt.builtIn) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.action_delete))
            }
        }
    }
}

@Composable
private fun WritingPromptDialog(
    initial: WritingPrompt?,
    onDismiss: () -> Unit,
    onSave: (WritingPrompt) -> Unit
) {
    var emoji by remember { mutableStateOf(initial?.emoji ?: "✍️") }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var instructions by remember { mutableStateOf(initial?.instructions.orEmpty()) }
    var useMyWords by remember { mutableStateOf(initial?.useMyWords ?: false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (initial == null) R.string.settings_writing_prompt_new else R.string.settings_writing_prompt_edit))
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = it.take(2) },
                    label = { Text(stringResource(R.string.settings_style_emoji)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.deck_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(stringResource(R.string.settings_writing_prompt_text)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.settings_writing_use_my_words),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = useMyWords, onCheckedChange = { useMyWords = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        WritingPrompt(
                            id = initial?.id.orEmpty(),
                            emoji = emoji.trim().ifBlank { "✍️" },
                            name = name.trim(),
                            instructions = instructions.trim(),
                            useMyWords = useMyWords
                        )
                    )
                },
                enabled = name.isNotBlank() && instructions.isNotBlank()
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun PracticeStyleDialog(
    initial: PracticeStyle?,
    onDismiss: () -> Unit,
    onSave: (PracticeStyle) -> Unit
) {
    var emoji by remember { mutableStateOf(initial?.emoji ?: "✨") }
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var instructions by remember { mutableStateOf(initial?.instructions.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.settings_style_new else R.string.settings_style_edit)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = emoji,
                    onValueChange = { emoji = it.take(2) },
                    label = { Text(stringResource(R.string.settings_style_emoji)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.deck_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    label = { Text(stringResource(R.string.settings_style_instructions)) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    stringResource(R.string.settings_style_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        PracticeStyle(
                            id = initial?.id.orEmpty(),
                            emoji = emoji.trim().ifBlank { "✨" },
                            name = name.trim(),
                            instructions = instructions.trim()
                        )
                    )
                },
                enabled = name.isNotBlank() && instructions.isNotBlank()
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DictionarySourceDropdown(
    selected: DictionarySource,
    onSelect: (DictionarySource) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.displayName,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.settings_dictionary_source)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DictionarySource.entries.forEach { source ->
                DropdownMenuItem(
                    text = { Text(source.displayName) },
                    onClick = {
                        onSelect(source)
                        expanded = false
                    }
                )
            }
        }
    }
}

/** Editable model id for [provider] with a preset list and a reset-to-default action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiModelEditor(
    provider: AiProvider,
    current: String,
    extraPresets: List<String>,
    onRefreshFree: (() -> Unit)?,
    onSave: (String) -> Unit,
    onReset: () -> Unit
) {
    var text by remember(provider, current) { mutableStateOf(current) }
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.settings_ai_model)) },
                singleLine = true,
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth()
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                (provider.presetModels + extraPresets).distinct().forEach { model ->
                    DropdownMenuItem(
                        text = { Text(model) },
                        onClick = {
                            text = model
                            expanded = false
                            onSave(model)
                        }
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(text) }, enabled = text.isNotBlank() && text.trim() != current) {
                Text(stringResource(R.string.action_save))
            }
            if (current != provider.defaultModel) {
                OutlinedButton(onClick = onReset) { Text(stringResource(R.string.settings_ai_model_reset)) }
            }
            if (onRefreshFree != null) {
                OutlinedButton(onClick = onRefreshFree) { Text(stringResource(R.string.settings_ai_refresh_free)) }
            }
        }
        Text(
            stringResource(R.string.settings_ai_model_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Provider chooser that also allows "none" (used for the optional fallback provider). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionalProviderDropdown(
    label: String,
    noneLabel: String,
    selected: AiProvider?,
    options: List<AiProvider>,
    onSelect: (AiProvider?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected?.displayName ?: noneLabel,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(noneLabel) },
                onClick = { onSelect(null); expanded = false }
            )
            options.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.displayName) },
                    onClick = { onSelect(provider); expanded = false }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AiProviderDropdown(
    selected: AiProvider,
    onSelect: (AiProvider) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.displayName,
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.settings_ai_provider)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AiProvider.entries.forEach { provider ->
                DropdownMenuItem(
                    text = { Text(provider.displayName) },
                    onClick = {
                        onSelect(provider)
                        expanded = false
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceDropdown(
    voices: List<String>,
    selected: String?,
    onSelect: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_voice), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Box {
            AssistChip(
                onClick = { expanded = true },
                enabled = voices.isNotEmpty(),
                label = { Text(selected ?: stringResource(R.string.settings_voice_default), maxLines = 1) }
            )
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.settings_voice_default)) },
                    onClick = { onSelect(null); expanded = false }
                )
                voices.forEach { voice ->
                    DropdownMenuItem(
                        text = { Text(voice) },
                        onClick = { onSelect(voice); expanded = false }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timeState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = true
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onConfirm(timeState.hour, timeState.minute) }) { Text(stringResource(R.string.action_set)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TimePicker(state = timeState)
            }
        }
    )
}
