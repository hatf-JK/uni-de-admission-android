package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ActiveView
import com.example.ui.components.HamburgerDrawerContent
import com.example.ui.components.TopNavHeader
import com.example.ui.screens.AnabinGradeScreen
import com.example.ui.screens.ChatWorkspaceScreen
import com.example.ui.screens.CostTimelineScreen
import com.example.ui.screens.NotesBookmarksScreen
import com.example.ui.screens.ProgramExplorerScreen
import com.example.ui.screens.ProvidersTuningScreen
import com.example.ui.screens.SecurityHealthScreen
import com.example.ui.theme.GermanUniAdvisorTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MainViewModel = viewModel()
            GermanUniAdvisorAppRoot(vm)
        }
    }
}

@Composable
private fun GermanUniAdvisorAppRoot(vm: MainViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.clearToast()
    }

    // Back press closes drawer first, then navigates secondary views back to Chat
    BackHandler(enabled = drawerState.isOpen || state.activeView != ActiveView.CHAT) {
        if (drawerState.isOpen) {
            scope.launch { drawerState.close() }
        } else {
            vm.navigate(ActiveView.CHAT)
        }
    }

    GermanUniAdvisorTheme(darkTheme = state.isDark) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                HamburgerDrawerContent(
                    activeView = state.activeView,
                    onSelectView = vm::navigate,
                    sessions = state.sessions,
                    activeSessionId = state.activeSessionId,
                    onSelectSession = vm::selectSession,
                    onDeleteSession = vm::deleteSession,
                    onNewChat = vm::newChat,
                    onClose = { scope.launch { drawerState.close() } },
                    dailyTokensUsed = state.dailyTokensUsed,
                    dailyTokenCap = state.tuning.dailyTokenCap,
                )
            },
        ) {
            Scaffold(
                topBar = {
                    TopNavHeader(
                        onOpenDrawer = { scope.launch { drawerState.open() } },
                        onNewChat = vm::newChat,
                        onOpenProviders = { vm.navigate(ActiveView.PROVIDERS) },
                        onGoHome = { vm.navigate(ActiveView.CHAT) },
                        activeProvider = state.tuning.activeProvider,
                        activeModel = state.tuning.activeModel,
                        providerConfigured = state.providerConfigured,
                        countryCode = state.tuning.countryCode,
                        intakeCycle = state.tuning.intakeCycle,
                        isDark = state.isDark,
                        onToggleTheme = vm::toggleTheme,
                    )
                },
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    when (state.activeView) {
                        ActiveView.CHAT -> ChatWorkspaceScreen(
                            messages = state.messages,
                            isStreaming = state.isStreaming,
                            activeProvider = state.tuning.activeProvider,
                            activeModel = state.tuning.activeModel,
                            providerConfigured = state.providerConfigured,
                            onSend = { text -> vm.sendMessage(text) },
                            onRerun = { promptText, runGroupId -> vm.sendMessage(promptText, runGroupId) },
                            onToggleBookmark = vm::toggleBookmark,
                            onFeedback = vm::setFeedback,
                            onSaveNote = vm::saveNote,
                            onStop = vm::stopStreaming,
                            onOpenSettings = { vm.navigate(ActiveView.PROVIDERS) },
                            onToast = vm::showToast,
                        )
                        ActiveView.NOTES -> NotesBookmarksScreen(
                            notes = state.notes,
                            bookmarks = state.bookmarks,
                            onSearchNotes = vm::refreshNotesAndBookmarks,
                            onCreateNote = { title, body, tags -> vm.saveNote(title, body, tags) },
                            onDeleteNote = vm::deleteNote,
                            onRemoveBookmark = { msgId -> vm.toggleBookmark(msgId, false) },
                            onOpenSession = vm::selectSession,
                            onToast = vm::showToast,
                        )
                        ActiveView.PROVIDERS -> ProvidersTuningScreen(
                            providers = state.providers,
                            tuning = state.tuning,
                            selectedProviderId = state.selectedProviderId,
                            modelOptions = state.modelOptions,
                            modelSource = state.modelSource,
                            discoveringModels = state.discoveringModels,
                            providerFeedback = state.providerFeedback,
                            dailyTokensUsed = state.dailyTokensUsed,
                            onSelectProviderTab = vm::selectProviderTab,
                            onRefreshModels = { pid, key, url -> vm.refreshModels(pid, key, url, silent = false) },
                            onSaveProviderKey = vm::saveProviderKey,
                            onActivateProviderModel = vm::activateProviderAndModel,
                            onWipeProviderKey = vm::wipeProviderKey,
                            onSaveTuning = vm::saveTuning,
                        )
                        ActiveView.PROGRAMS -> ProgramExplorerScreen(
                            programs = state.allPrograms,
                        )
                        ActiveView.ANABIN -> AnabinGradeScreen(
                            anabinResult = state.anabinResult,
                            gradeResult = state.gradeResult,
                            onCheckAnabin = vm::runAnabinCheck,
                            onComputeGrade = vm::runBavarianGrade,
                        )
                        ActiveView.COST_TIMELINE -> CostTimelineScreen(
                            costResult = state.costResult,
                            timelineResult = state.timelineResult,
                            onCalculate = vm::runCostAndTimeline,
                        )
                        ActiveView.SECURITY -> SecurityHealthScreen(
                            universityCount = state.universityCount,
                            programCount = state.allPrograms.size,
                            chunkCount = state.chunkCount,
                            anabinCount = state.anabinCount,
                            selfTestResults = state.selfTestResults,
                            runningSelfTest = state.runningSelfTest,
                            onRunSelfTest = vm::runSecuritySelfTest,
                        )
                    }
                }
            }
        }
    }
}
