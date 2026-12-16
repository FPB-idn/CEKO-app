package com.example.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
sealed interface AppRoute {
    @Serializable
    data object Map : AppRoute

    @Serializable
    data object Customers : AppRoute

    @Serializable
    data object Chat : AppRoute

    @Serializable
    data object Database : AppRoute

    @Serializable
    data object Admin : AppRoute

    @Serializable
    data object KwhDeviation : AppRoute
}
