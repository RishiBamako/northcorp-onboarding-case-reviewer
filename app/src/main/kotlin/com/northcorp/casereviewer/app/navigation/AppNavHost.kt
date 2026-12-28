package com.northcorp.casereviewer.app.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.northcorp.casereviewer.feature.cases.CasesScreen
import com.northcorp.casereviewer.feature.cases.CreateCaseScreen
import com.northcorp.casereviewer.feature.history.HistoryScreen
import com.northcorp.casereviewer.feature.review.ReviewScreen
import com.northcorp.casereviewer.feature.settings.SettingsScreen
import kotlinx.serialization.Serializable

@Serializable
data object CasesRoute

@Serializable
data class ReviewRoute(
    val caseId: String,
    val runId: String? = null,
)

@Serializable
data object CreateCaseRoute

@Serializable
data object HistoryRoute

@Serializable
data object SettingsRoute

@Composable
fun AppNavHost() {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = CasesRoute,
    ) {
        composable<CasesRoute> {
            CasesScreen(
                onCaseClick = { caseId -> navController.navigate(ReviewRoute(caseId = caseId)) },
                onCreateClick = { navController.navigate(CreateCaseRoute) },
                onHistoryClick = { navController.navigate(HistoryRoute) },
                onSettingsClick = { navController.navigate(SettingsRoute) },
            )
        }
        composable<ReviewRoute> {
            ReviewScreen(onBack = { navController.popBackStack() })
        }
        composable<CreateCaseRoute> {
            CreateCaseScreen(
                onBack = { navController.popBackStack() },
                onCreated = { caseId ->
                    navController.navigate(ReviewRoute(caseId = caseId)) {
                        popUpTo<CreateCaseRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<HistoryRoute> {
            HistoryScreen(
                onBack = { navController.popBackStack() },
                onOpenReview = { caseId, runId ->
                    navController.navigate(ReviewRoute(caseId = caseId, runId = runId))
                },
            )
        }
        composable<SettingsRoute> {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
