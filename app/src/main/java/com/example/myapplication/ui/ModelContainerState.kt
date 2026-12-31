package com.example.myapplication.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.myapplication.render.ProjectedLabel

class ModelContainerState(
    val id: Long,
    val title: String,
    x: Float,
    y: Float,
    width: Float,
    height: Float,
) {
    var x by mutableFloatStateOf(x)
    var y by mutableFloatStateOf(y)
    var width by mutableFloatStateOf(width)
    var height by mutableFloatStateOf(height)
    var interactionMode by mutableStateOf(false)
    var labelsVisible by mutableStateOf(false)
    var ready by mutableStateOf(false)
    var labels by mutableStateOf<List<ProjectedLabel>>(emptyList())
}
