package com.example.myapplication.ui

import android.view.SurfaceView
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.myapplication.R
import com.example.myapplication.model.CatalogModel
import com.example.myapplication.model.ModelCatalog
import com.example.myapplication.render.FilamentRuntime

private const val MAX_MODELS = 8

@Composable
fun ViewerScreen() {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val surfaceView = remember { SurfaceView(context) }
    val runtime = remember { FilamentRuntime(context, surfaceView) }
    val models = remember { mutableStateListOf<ModelContainerState>() }
    var pickerVisible by remember { mutableStateOf(false) }
    var spawnIndex by remember { mutableIntStateOf(0) }
    var screenWidth by remember { mutableStateOf(0f) }
    var screenHeight by remember { mutableStateOf(0f) }

    DisposableEffect(lifecycleOwner, runtime) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> runtime.resume()
                Lifecycle.Event.ON_PAUSE -> runtime.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runtime.destroy()
        }
    }

    DisposableEffect(runtime, models) {
        runtime.onModelReady = { id ->
            models.firstOrNull { it.id == id }?.ready = true
        }
        runtime.onLabelsUpdated = { labels ->
            val grouped = labels.groupBy { it.modelId }
            models.forEach { model ->
                val next = grouped[model.id].orEmpty()
                if (model.labels.isNotEmpty() || next.isNotEmpty()) {
                    model.labels = next
                }
            }
        }
        onDispose {
            runtime.onModelReady = null
            runtime.onLabelsUpdated = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF1B1E24)),
    ) {
        AndroidView(
            factory = { surfaceView },
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { size ->
                    screenWidth = size.width.toFloat()
                    screenHeight = size.height.toFloat()
                },
        )

        models.forEachIndexed { index, model ->
            LaunchedEffect(model.interactionMode) {
                runtime.setInteractionMode(model.id, model.interactionMode)
            }
            LaunchedEffect(model.labelsVisible) {
                runtime.setLabelsVisible(model.id, model.labelsVisible)
                if (!model.labelsVisible) model.labels = emptyList()
            }
            ModelContainer(
                state = model,
                zIndex = index.toFloat(),
                screenWidth = screenWidth.coerceAtLeast(1f),
                screenHeight = screenHeight.coerceAtLeast(1f),
                onBringToFront = {
                    if (models.lastOrNull()?.id != model.id) {
                        models.remove(model)
                        models.add(model)
                    }
                },
                onMovedOrResized = {
                    runtime.updateContainer(model.id, model.x, model.y, model.width, model.height)
                },
                onRotate = { dx, dy -> runtime.rotate(model.id, dx, dy) },
                onZoom = { scale -> runtime.zoom(model.id, scale) },
                onClose = {
                    models.removeAll { it.id == model.id }
                    runtime.removeModel(model.id)
                },
            )
        }

        Text(
            text = stringResource(R.string.add_model),
            color = Color.White,
            fontSize = 15.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 20.dp)
                .background(Color(0xFF2563EB), RoundedCornerShape(8.dp))
                .clickable { pickerVisible = true }
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .zIndex(100f),
        )

        if (pickerVisible) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Color(0xF011151C))
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .padding(16.dp)
                    .zIndex(110f),
            ) {
                ModelCatalog.models.forEach { catalogModel ->
                    Text(
                        text = catalogModel.displayName,
                        color = Color.White,
                        fontSize = 15.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp)
                            .background(Color(0xFF1F2937), RoundedCornerShape(8.dp))
                            .clickable {
                                pickerVisible = false
                                addModel(
                                    catalogModel = catalogModel,
                                    models = models,
                                    runtime = runtime,
                                    spawnIndex = spawnIndex,
                                    screenWidth = screenWidth,
                                    density = density.density,
                                    onSpawned = { spawnIndex += 1 },
                                    onLimitReached = {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.max_models, MAX_MODELS),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    },
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                Text(
                    text = stringResource(R.string.close_picker),
                    color = Color.White,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF243044), RoundedCornerShape(8.dp))
                        .clickable { pickerVisible = false }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

private fun addModel(
    catalogModel: CatalogModel,
    models: MutableList<ModelContainerState>,
    runtime: FilamentRuntime,
    spawnIndex: Int,
    screenWidth: Float,
    density: Float,
    onSpawned: () -> Unit,
    onLimitReached: () -> Unit,
) {
    if (runtime.loadedCount() >= MAX_MODELS) {
        onLimitReached()
        return
    }
    val gap = 12f * density
    val available = screenWidth.coerceAtLeast(320f * density)
    val containerW = ((available - gap * 3) / 2f).coerceIn(160f * density, 220f * density)
    val containerH = containerW * 1.12f
    val col = spawnIndex % 2
    val row = spawnIndex / 2
    val startX = gap + col * (containerW + gap)
    val startY = gap + 24f * density + row * (containerH + gap)
    val id = runtime.addModel(
        assetPath = catalogModel.assetPath,
        x = startX,
        y = startY,
        width = containerW,
        height = containerH,
    )
    models += ModelContainerState(
        id = id,
        title = catalogModel.displayName,
        x = startX,
        y = startY,
        width = containerW,
        height = containerH,
    )
    onSpawned()
}
