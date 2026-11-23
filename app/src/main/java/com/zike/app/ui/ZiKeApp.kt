package com.zike.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun ZiKeApp(state: UiState, vm: AppViewModel) {
    // System back matches the on-screen Back affordance. Without this the
    // gesture finishes the activity from any sub-screen and dumps the user on
    // the phone launcher. Dismiss an error dialog before leaving the screen.
    // After a restore the database has been replaced and the process must
    // restart, so back navigation is disabled.
    BackHandler(
        enabled = !state.restoreNeedsRestart &&
            (state.screen != Screen.HOME || state.error != null),
    ) {
        if (state.error != null) {
            vm.dismissError()
        } else {
            vm.go(if (state.screen == Screen.WORD) Screen.WORDS else Screen.HOME)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Edge-to-edge is on, so content must stay clear of the status bar,
        // navigation bar and keyboard. The Surface still paints underneath.
        Box(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            when (state.screen) {
                Screen.HOME -> HomeScreen(
                    state = state,
                    onPaste = { vm.go(Screen.PASTE) },
                    onReview = { vm.go(Screen.REVIEW) },
                    onRetired = { vm.go(Screen.RETIRED) },
                    onDismissImport = vm::dismissImport,
                    onFix = { vm.go(Screen.FIX) },
                    onWords = { vm.go(Screen.WORDS) },
                    onSettings = { vm.go(Screen.SETTINGS) },
                )

                Screen.PASTE -> PasteScreen(
                    state = state,
                    onPreview = vm::preview,
                    onImport = { text -> vm.importNow(text) },
                    onBack = { vm.go(Screen.HOME) },
                    onFix = { vm.go(Screen.FIX) },
                )

                Screen.REVIEW -> ReviewScreen(
                    state = state,
                    onReveal = vm::reveal,
                    onSpeak = vm::speakCurrent,
                    onCheckProduce = vm::checkProduce,
                    onRate = vm::rate,
                    onRetire = vm::retireCurrent,
                    onBack = { vm.go(Screen.HOME) },
                )

                Screen.RETIRED -> RetiredScreen(
                    state = state,
                    onRestore = vm::restore,
                    onBack = { vm.go(Screen.HOME) },
                )

                Screen.FIX -> FixScreen(
                    state = state,
                    onFix = vm::fixPending,
                    onDiscard = vm::discardPending,
                    onBack = { vm.go(Screen.HOME) },
                )

                Screen.WORDS -> WordsScreen(
                    state = state,
                    onSearch = vm::searchWords,
                    onOpen = vm::openWord,
                    onAdd = vm::addDictionaryWord,
                    onBack = { vm.go(Screen.HOME) },
                )

                Screen.WORD -> WordDetailScreen(
                    state = state,
                    onPractice = vm::practiceWord,
                    onBack = { vm.go(Screen.WORDS) },
                    onSaveGloss = vm::updateWordGloss,
                    onEditWord = vm::editWord,
                )

                Screen.SETTINGS -> SettingsScreen(
                    state = state,
                    onExport = vm::exportBackup,
                    onRequestRestore = vm::requestRestore,
                    onConfirmRestore = vm::confirmRestore,
                    onCancelRestore = vm::cancelRestore,
                    onDismissMessage = vm::dismissBackupMessage,
                    onBack = { vm.go(Screen.HOME) },
                )
            }
        }
    }

    state.pendingWordMerge?.let { merge ->
        AlertDialog(
            onDismissRequest = vm::dismissWordMerge,
            confirmButton = {
                TextButton(onClick = vm::confirmWordMerge) { Text("Merge") }
            },
            dismissButton = {
                TextButton(onClick = vm::dismissWordMerge) { Text("Cancel") }
            },
            title = { Text("Merge words?") },
            text = {
                Text(
                    "A word with this reading already exists: ${merge.targetLabel}. " +
                        "Merging will move this word's cards, review history, and occurrences into the existing word. " +
                        "This cannot be undone automatically."
                )
            },
            modifier = Modifier.padding(16.dp),
        )
    }

    state.error?.let { message ->
        AlertDialog(
            onDismissRequest = vm::dismissError,
            confirmButton = {
                TextButton(onClick = vm::dismissError) { Text("OK") }
            },
            title = { Text("Notice") },
            text = { Text(message) },
            modifier = Modifier.padding(16.dp),
        )
    }
}

/** Convenience used by MainActivity; keeps the ViewModel wiring in one place. */
@Composable
fun ZiKeApp(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    ZiKeApp(state = state, vm = vm)
}
