package com.example.goalpreceptor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube

internal enum class HomeSection { Profile, Archive, Completed }

@Composable
internal fun HomeMenu(onOpen: (HomeSection) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TaskIconButton(Icons.Default.Menu, stringResource(R.string.main_menu), onClick = { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.profile)) },
                leadingIcon = { Icon(Icons.Default.AccountCircle, contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpen(HomeSection.Profile)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.archived_cubes)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_archive), contentDescription = null) },
                onClick = {
                    expanded = false
                    onOpen(HomeSection.Archive)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.completed_cubes)) },
                leadingIcon = { CompletionBadge() },
                onClick = {
                    expanded = false
                    onOpen(HomeSection.Completed)
                },
            )
        }
    }
}

@Composable
internal fun HomeSectionPage(
    section: HomeSection,
    cubes: List<Cube>,
    onBack: () -> Unit,
    onOpenCube: (Cube) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        when (section) {
            HomeSection.Profile -> {
                CubePageHeader(stringResource(R.string.profile), onBack)
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.AccountCircle, contentDescription = null)
                    Text(stringResource(R.string.local_profile), Modifier.padding(start = 12.dp))
                }
            }
            HomeSection.Archive, HomeSection.Completed -> {
                val isArchive = section == HomeSection.Archive
                CubePageHeader(stringResource(if (isArchive) R.string.archived_cubes else R.string.completed_cubes), onBack)
                CubeSearchPage(
                    cubes = cubes,
                    query = query,
                    isActive = true,
                    onQueryChange = onQueryChange,
                    onOpen = onOpenCube,
                    showHeading = false,
                    emptyLabel = if (isArchive) R.string.no_archived_cubes else R.string.no_completed_cubes,
                )
            }
        }
    }
}
