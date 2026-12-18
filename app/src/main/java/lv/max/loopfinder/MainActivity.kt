package lv.max.loopfinder

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import coil.request.CachePolicy
import coil.request.ImageRequest
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.SubcomposeAsyncImage
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {
    private val vm: SearchViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LoopTheme {
                val state by vm.state.collectAsStateWithLifecycle()
                val live by vm.online.collectAsStateWithLifecycle()
                val demo = !live
                var keyDialog by rememberSaveable { mutableStateOf(false) }
                if (keyDialog) KeyDialog(demo, { keyDialog = false }) {
                    vm.configureKey(it)
                    keyDialog = false
                }
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = "search") {
                    composable("search") {
                        SearchScreen(state, demo, vm::updateQuery, vm::retrySearch,
                            { vm.loadMore() }, { vm.loadMore(retry = true) },
                            { nav.navigate("gif/" + Uri.encode(it.id)) { launchSingleTop = true } },
                            { keyDialog = true })
                    }
                    composable("gif/{id}") { entry ->
                        val gif = state.items.firstOrNull { it.id == entry.arguments?.getString("id") }
                        DetailScreen(gif, demo) { nav.popBackStack() }
                    }
                }
            }
        }
    }
}

private val Light = lightColorScheme(
    primary = Color(0xFF523DB0), background = Color(0xFFF9F7FF),
    surface = Color(0xFFFFFBFF), secondaryContainer = Color(0xFFE9E0FF)
)
private val Dark = darkColorScheme(
    primary = Color(0xFFC9B9FF), background = Color(0xFF14111C),
    surface = Color(0xFF1E1929), secondaryContainer = Color(0xFF3D3156)
)

@Composable
private fun LoopTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)

@Composable
private fun SearchScreen(
    state: SearchState, demo: Boolean, onQuery: (String) -> Unit, onRetry: () -> Unit,
    onMore: () -> Unit, onPageRetry: () -> Unit, onItem: (GifItem) -> Unit, onKey: () -> Unit
) {
    val grid = rememberLazyGridState()
    LaunchedEffect(state.query) {
        if (grid.firstVisibleItemIndex != 0 || grid.firstVisibleItemScrollOffset != 0)
            grid.scrollToItem(0)
    }
    val nearEnd by remember(grid, state.items.size) {
        derivedStateOf {
            val end = grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            state.items.isNotEmpty() && end >= (state.items.size - 5).coerceAtLeast(0)
        }
    }
    LaunchedEffect(nearEnd, state.nextOffset, state.loadingMore, state.pageError) {
        if (nearEnd && state.nextOffset != null && !state.loadingMore && state.pageError == null) onMore()
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("Loop Finder", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                TextButton(onClick = onKey) { Text(if (demo) "Connect GIPHY" else "API key") }
            }
            OutlinedTextField(
                value = state.query, onValueChange = onQuery, singleLine = true,
                label = { Text("Search GIFs") }, placeholder = { Text(if (demo) "Try demo or orbit" else "Try cats or space") },
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                trailingIcon = if (state.query.isNotEmpty()) ({ TextButton(onClick = { onQuery("") }) { Text("Clear") } }) else null
            )
            SourceLabel(demo)
            Spacer(Modifier.height(6.dp))
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            when {
                state.loading && state.items.isEmpty() -> StatusPanel("Looking for GIFs…")
                state.error != null -> StatusPanel(state.error, action = onRetry, actionLabel = "Try again")
                state.query.isBlank() -> StatusPanel(
                    if (demo) "Explore the sample loops" else "Find a GIF for any moment",
                    if (demo) "Offline demo. Add a GIPHY key to the project for live search." else "Results appear as you type.",
                    if (demo) ({ onQuery("demo") }) else null, "Try demo"
                )
                state.searched && state.items.isEmpty() -> StatusPanel("No GIFs found", "Try a different search.")
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(140.dp), state = grid,
                    contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.items, key = { it.id }) { gif ->
                        Card(onClick = { onItem(gif) }, shape = RoundedCornerShape(16.dp)) {
                            GifImage(gif.preview, gif.title, Modifier.fillMaxWidth().aspectRatio(1.3f), ContentScale.Crop)
                            Text(gif.title, Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (state.loadingMore || state.pageError != null) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            if (state.loadingMore) Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else StatusPanel(state.pageError.orEmpty(), action = onPageRetry, actionLabel = "Retry page")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceLabel(demo: Boolean) {
    if (demo) {
        Surface(shape = RoundedCornerShape(99.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
            Text("Offline demo", Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    } else {
        Image(painterResource(R.drawable.powered_by_giphy), "Powered by GIPHY",
            Modifier.width(128.dp).height(24.dp).background(Color.Black).padding(3.dp), contentScale = ContentScale.Fit)
    }
}

@Composable
private fun KeyDialog(demo: Boolean, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    val value = key.trim()
    val valid = value.isNotEmpty() && value.length <= 200 &&
        value.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Connect GIPHY") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Enter a developer API key from developers.giphy.com. The app keeps it only until the process closes.")
                OutlinedTextField(key, { key = it.take(200) }, label = { Text("API key") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (!demo && BuildConfig.GIPHY_API_KEY.isBlank()) {
                    TextButton(onClick = { onSave("") }) { Text("Switch to offline demo") }
                }
            }
        },
        confirmButton = { Button(onClick = { onSave(value) }, enabled = valid) { Text("Connect") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun StatusPanel(title: String, hint: String? = null, action: (() -> Unit)? = null, actionLabel: String = "") {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        action?.let { Button(onClick = it) { Text(actionLabel) } }
    }
}

@Composable
private fun GifImage(url: String, title: String, modifier: Modifier, scale: ContentScale) {
    val context = LocalContext.current
    val request = remember(context, url) {
        ImageRequest.Builder(context).data(url).apply {
            if (url.startsWith("https://")) {
                diskCachePolicy(CachePolicy.DISABLED)
                memoryCachePolicy(CachePolicy.DISABLED)
            }
        }.build()
    }
    SubcomposeAsyncImage(
        model = request, contentDescription = title, contentScale = scale,
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        loading = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("GIF unavailable", style = MaterialTheme.typography.labelMedium)
            }
        }
    )
}

@Composable
private fun DetailScreen(gif: GifItem?, demo: Boolean, onBack: () -> Unit) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets)) {
            val imageHeight = (maxHeight * 0.66f).coerceIn(120.dp, 460.dp)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onBack) { Text("‹ Search") }
                    SourceLabel(demo)
                }
                if (gif == null) {
                    StatusPanel("GIF no longer available", "Go back and search again.", onBack, "Back to search")
                } else {
                    Text(gif.title, Modifier.padding(vertical = 12.dp),
                        style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    GifImage(gif.full, gif.title, Modifier.fillMaxWidth().height(imageHeight).clip(RoundedCornerShape(22.dp)),
                        ContentScale.Fit)
                    Text(if (demo) "Bundled sample animation" else "Original GIF from GIPHY",
                        Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 780)
@Composable
private fun SearchPreview() {
    LoopTheme {
        SearchScreen(SearchState(), true, {}, {}, {}, {}, {}, {})
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 780)
@Composable
private fun DetailPreview() {
    LoopTheme {
        DetailScreen(GifItem("demo-0", "Orbit", "file:///android_asset/loop_0.gif", "file:///android_asset/loop_0.gif"), true) {}
    }
}
