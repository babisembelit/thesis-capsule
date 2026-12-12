package com.thesis_capsule

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.thesis_capsule.capsule.ArchiveScreen
import com.thesis_capsule.capsule.CapsuleScreen
import com.thesis_capsule.capsule.CapsuleViewModel
import com.thesis_capsule.capsule.HomeScreen
import com.thesis_capsule.capsule.MakeScreen
import com.thesis_capsule.capsule.PointsScreen
import com.thesis_capsule.capsule.score
import com.thesis_capsule.capsule.WaitingScreen
import com.thesis_capsule.token.SearchScreen
import com.thesis_capsule.token.TokenScreen
import com.thesis_capsule.token.TokenViewModel
import com.thesis_capsule.ui.SoftButton
import com.thesis_capsule.ui.shortAddress
import com.thesis_capsule.ui.theme.ThesisCapsuleTheme

private sealed interface Screen {
    val title: String

    data object Home : Screen { override val title = "Thesis Capsule" }
    data object Search : Screen { override val title = "Pick a token" }
    data object Token : Screen { override val title = "Today's numbers" }
    data object Make : Screen { override val title = "New capsule" }
    data object Wallet : Screen { override val title = "Wallet and settings" }
    data object Waiting : Screen { override val title = "Waiting" }
    data object Archive : Screen { override val title = "Archive" }
    data object Points : Screen { override val title = "Points and title" }
    data class Capsule(val id: String) : Screen { override val title = "Capsule" }
}

/** The screen on top, and how deep it is, so that going back slides the other way. */
private data class Place(val screen: Screen, val depth: Int) {
    val key get() = "$depth:$screen"
}

/** The open screens. Kept here so that they survive a switch between light and dark mode. */
private class Navigation : ViewModel() {
    val screens = mutableStateListOf<Screen>(Screen.Home)
}

class MainActivity : ComponentActivity() {
    private val navigation by viewModels<Navigation> { viewModelFactory { initializer { Navigation() } } }

    private val wallet get() = (application as ThesisCapsuleApp).wallet

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openFromWidget(intent)
        setContent { ThesisCapsuleTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFromWidget(intent)
    }

    // Every wallet request leaves the app through here.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        wallet.direct(intent)
        @Suppress("DEPRECATION")
        super.startActivityForResult(intent, requestCode, options)
    }

    private fun openFromWidget(intent: Intent) {
        val screen = Screen.Capsule(intent.getStringExtra(CAPSULE_ID) ?: return)
        if (navigation.screens.last() != screen) navigation.screens += screen
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun App() {
        val capsuleModel: CapsuleViewModel = viewModel()
        val tokenModel: TokenViewModel = viewModel()
        val address by capsuleModel.address.collectAsStateWithLifecycle()
        val draft by capsuleModel.draft.collectAsStateWithLifecycle()
        val screens = navigation.screens
        val keptState = rememberSaveableStateHolder()
        val place = Place(screens.last(), screens.size)

        // A second tap during the page transition must not open the same screen twice.
        fun go(screen: Screen) { if (screens.last() != screen) screens += screen }
        fun back() {
            if (screens.size == 1) return
            keptState.removeState(place.key) // Forget the scroll position of the screen that is left.
            screens.removeAt(screens.lastIndex)
        }
        BackHandler(enabled = screens.size > 1) { back() }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            topBar = {
                TopAppBar(
                    title = {
                        val style = MaterialTheme.typography.titleLarge
                        // The bar has a fixed height, so with large text the title shrinks instead of taking two lines.
                        Text(
                            place.screen.title,
                            style = style,
                            autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = style.fontSize, stepSize = 0.5.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    },
                    navigationIcon = {
                        if (place.depth > 1) {
                            IconButton(onClick = ::back) { Icon(painterResource(R.drawable.ic_back), contentDescription = "Back") }
                        }
                    },
                    actions = {
                        if (place.screen != Screen.Wallet) {
                            SoftButton(address?.let(::shortAddress) ?: "Wallet", onClick = { go(Screen.Wallet) }, Modifier.padding(end = 12.dp), minHeight = 40.dp)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                )
            },
        ) { innerPadding ->
            val modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
            val isPlaying by capsuleModel.isPlaying.collectAsStateWithLifecycle()
            val sample by capsuleModel.sample.collectAsStateWithLifecycle()
            val capsules by capsuleModel.capsules.collectAsStateWithLifecycle()

            AnimatedContent(
                targetState = place,
                transitionSpec = {
                    val direction = if (targetState.depth >= initialState.depth) 1 else -1
                    (slideInHorizontally { it / 4 * direction } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 4 * direction } + fadeOut())
                },
                label = "screens",
            ) { shown ->
                keptState.SaveableStateProvider(shown.key) {
                    when (val screen = shown.screen) {
                        Screen.Home -> HomeScreen(
                            capsules,
                            sample = sample,
                            draftSymbol = draft?.numbers?.symbol,
                            onNew = { tokenModel.setQuery(""); go(Screen.Search) },
                            onContinue = { go(Screen.Make) },
                            onOpen = { go(Screen.Capsule(it)) },
                            onSeeWaiting = { go(Screen.Waiting) },
                            onSeeArchive = { go(Screen.Archive) },
                            modifier = modifier,
                        )
                        Screen.Waiting -> WaitingScreen(capsules.orEmpty(), onOpen = { go(Screen.Capsule(it)) }, modifier)
                        Screen.Archive -> ArchiveScreen(capsules.orEmpty(), onOpen = { go(Screen.Capsule(it)) }, onPoints = { go(Screen.Points) }, modifier)
                        Screen.Points -> PointsScreen(capsules.orEmpty().score(), modifier)
                        Screen.Search -> {
                            val search by tokenModel.search.collectAsStateWithLifecycle()
                            SearchScreen(search, tokenModel::setQuery, onSelect = { tokenModel.select(it); go(Screen.Token) }, modifier)
                        }
                        Screen.Token -> {
                            val token by tokenModel.selected.collectAsStateWithLifecycle()
                            token?.let { state ->
                                TokenScreen(
                                    state,
                                    onRetry = { tokenModel.select(state.token) },
                                    onMake = { capsuleModel.startDraft(it); go(Screen.Make) },
                                    modifier = modifier,
                                )
                            }
                        }
                        Screen.Make -> {
                            draft?.let {
                                MakeScreen(
                                    it,
                                    isPlaying,
                                    capsuleModel,
                                    onSeal = {
                                        capsuleModel.seal(this@MainActivity) { id ->
                                            screens.clear()
                                            screens += Screen.Home
                                            screens += Screen.Capsule(id)
                                        }
                                    },
                                    modifier = modifier,
                                )
                            }
                        }
                        is Screen.Capsule -> {
                            val findings by capsuleModel.findings.collectAsStateWithLifecycle()
                            (capsules.orEmpty() + sample).find { it.id == screen.id }?.let { CapsuleScreen(it, findings, isPlaying, capsuleModel, modifier) }
                        }
                        Screen.Wallet -> {
                            val error by capsuleModel.walletError.collectAsStateWithLifecycle()
                            val mayUseAi by capsuleModel.mayUseAi.collectAsStateWithLifecycle()
                            SettingsScreen(
                                address,
                                error,
                                otherWallets = wallet::others,
                                onConnect = { capsuleModel.connect(this@MainActivity, it) },
                                onDisconnect = { capsuleModel.disconnect() },
                                mayUseAi = mayUseAi,
                                onMayUseAi = capsuleModel::setMayUseAi,
                                widget = (application as ThesisCapsuleApp).widget,
                                score = capsules.orEmpty().score(),
                                onPoints = { go(Screen.Points) },
                                modifier = modifier,
                            )
                        }
                    }
                }
            }
        }
        SeekerConnectDialogs(capsuleModel.dialogs)
    }

    // A recording or playback must not go on while the app is out of sight.
    override fun onStop() {
        super.onStop()
        val model = ViewModelProvider(this)[CapsuleViewModel::class.java]
        model.stopRecording()
        model.stopPlaying()
    }

    companion object {
        private const val CAPSULE_ID = "capsule"

        /** Opens the app, at capsule [id] if there is one. */
        fun intent(context: Context, id: String?): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(CAPSULE_ID, id)
    }
}
