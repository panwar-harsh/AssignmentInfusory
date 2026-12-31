package com.example.myapplication.model

data class CatalogModel(
    val displayName: String,
    val assetPath: String,
)

object ModelCatalog {
    val models = listOf(
        CatalogModel("Light bulb", "models/Bulb.glb"),
        CatalogModel("Fiagena", "models/Fiagena.glb"),
        CatalogModel("Lungs", "models/Lungs.glb"),
        CatalogModel("Microscope", "models/Microscope.glb"),
        CatalogModel("Solar system", "models/solarsystem.glb"),
    )
}
