package com.example.pocketlibrary

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import com.example.pocketlibrary.ui.LibraryScreen
import com.example.pocketlibrary.ui.SearchScreen
import com.example.pocketlibrary.ui.PocketLibraryTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable


enum class AppTab { Search, Library }

@Composable
fun App() {
    PocketLibraryTheme {
        val tabSaver = remember {
            Saver<AppTab, String>(
                save = { it.name },
                restore = { AppTab.valueOf(it) }
            )
        }
        var currentTab by rememberSaveable(stateSaver = tabSaver) { mutableStateOf(AppTab.Search) }

        Scaffold(
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentTab == AppTab.Search,
                        onClick = { currentTab = AppTab.Search },
                        icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        label = { Text(stringResource(id = R.string.tab_search)) }
                    )
                    NavigationBarItem(
                        selected = currentTab == AppTab.Library,
                        onClick = { currentTab = AppTab.Library },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
                        label = { Text(stringResource(id = R.string.tab_library)) }
                    )
                }
            }
        ) { paddingValues ->
            val contentModifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
            val config = LocalConfiguration.current
            val isTablet = config.smallestScreenWidthDp >= 600

            when (currentTab) {
                AppTab.Search -> SearchScreen(
                    modifier = contentModifier,
                    isTablet = isTablet
                )
                AppTab.Library -> LibraryScreen(
                    modifier = contentModifier,
                    isTablet = isTablet
                )
            }
        }
    }
}