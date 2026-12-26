package com.outlandishomar.purepdf

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.HapticFeedbackConstants
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import com.outlandishomar.purepdf.tools.PdfTool

import java.text.SimpleDateFormat
import java.util.*
val sfProFontFamily = FontFamily(
    Font(R.font.sf_pro_regular, FontWeight.Normal),
    Font(R.font.sf_pro_bold, FontWeight.Bold)
)
// ── Brand color ──
private val PurePdfRed = Color(0xFFCC3333)

data class ListPdfItem(val uri: String, val name: String, val timestamp: Long)

// ── Root ──

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    recentItems: List<RecentPdf>,
    onOpenPdfClick: () -> Unit,
    onRecentClick: (RecentPdf) -> Unit,
    onToggleFavorite: (RecentPdf) -> Unit,
    onToolClick: (PdfTool) -> Unit,
    onLicencesClick: () -> Unit,
    onThemeChanged: (String) -> Unit,
    currentTheme: String,
    onListClick: (String) -> Unit,
    onPickFiles: () -> Unit,
    pendingFiles: List<Uri>,
    onClearPendingFiles: () -> Unit,
    onFileClick: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedPdfForInfo by remember { mutableStateOf<RecentPdf?>(null) }
    var isGridView by remember { mutableStateOf(true) }
    var showOnlyFavorites by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }
    val isDark = isSystemInDarkTheme()


    val filteredList = remember(recentItems, query, showOnlyFavorites) {
        var list = if (query.isBlank()) recentItems
        else recentItems.filter { it.name.contains(query, ignoreCase = true) }
        
        if (showOnlyFavorites) {
            list = list.filter { it.isFavorite }
        }
        list
    }

    if (selectedPdfForInfo != null) {
        FileInfoDialog(
            pdf = selectedPdfForInfo!!,
            onDismiss = { selectedPdfForInfo = null }
        )
    }

    SlidePageHost(
        page = if (showSettingsScreen) true else null,
        onBack = { showSettingsScreen = false },
        pageContent = {
            SettingsScreen(
                onBackClick = { showSettingsScreen = false },
                onThemeChanged = onThemeChanged,
                currentTheme = currentTheme,
                onLicencesClick = onLicencesClick
            )
        }
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = { PurePdfTopBar(onInfoClick = { showSettingsScreen = true }) }
        ) { innerPadding ->
            val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
            val coroutineScope = rememberCoroutineScope()
            val surfaceColor = MaterialTheme.colorScheme.surface

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // ── Horizontal Pager ──
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> ListsTabContent(
                            isDark = isDark,
                            onListClick = onListClick,
                            onPickFiles = onPickFiles,
                            pendingFiles = pendingFiles,
                            onClearPendingFiles = onClearPendingFiles
                        )
                        1 -> RecentTabContent(
                            items = filteredList,
                            query = query,
                            onQueryChange = { query = it },
                            isGridView = isGridView,
                            onViewToggle = { isGridView = it },
                            showOnlyFavorites = showOnlyFavorites,
                            onToggleShowOnlyFavorites = { showOnlyFavorites = it },
                            onItemClick = onRecentClick,
                            onItemLongClick = { pdf -> selectedPdfForInfo = pdf },
                            onToggleFavorite = onToggleFavorite,
                            isDark = isDark
                        )
                        2 -> ToolsPage(
                            onToolClick = onToolClick,
                            isDark = isDark
                        )
                    }
                }

                // Soft bottom scrim so scrolling content glides behind the floating nav bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    surfaceColor.copy(alpha = 0.85f)
                                )
                            )
                        )
                )

                // ── Floating Bottom Nav Bar + Open PDF FAB ──
                FloatingBottomNavRow(
                    selectedPage = pagerState.currentPage,
                    isDark = isDark,
                    onSelectPage = { index ->
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(index)
                        }
                    },
                    onOpenPdfClick = onOpenPdfClick,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                )
            }
        }
    }
}

@Composable
private fun FloatingBottomNavRow(
    selectedPage: Int,
    isDark: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenPdfClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val barColor = if (isDark) Color(0xFF1A1B1F).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f)
    val barBorder = if (isDark) Color(0xFF2B2D33) else Color(0xFFE4E4E8)
    val inactiveColor = if (isDark) Color(0xFF9E9EA6) else Color(0xFF66666E)
    val view = LocalView.current
    val tabTitles = listOf("Lists", "Recent", "Tools")
    val tabIcons = listOf<Any>(R.drawable.listsonered, Icons.Default.Description, Icons.Default.Build)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = barColor,
            border = BorderStroke(1.dp, barBorder),
            shadowElevation = if (isDark) 14.dp else 10.dp,
            modifier = Modifier
                .weight(1f)
                .height(58.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val segmentWidth = maxWidth / tabTitles.size
                val pillOffset by animateDpAsState(
                    targetValue = segmentWidth * selectedPage,
                    animationSpec = spring(
                        dampingRatio = 0.82f,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "bottomNavPill"
                )

                Surface(
                    shape = CircleShape,
                    color = PurePdfRed,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .offset(x = pillOffset)
                        .width(segmentWidth)
                        .fillMaxHeight()
                ) {}

                Row(modifier = Modifier.fillMaxSize()) {
                    tabTitles.forEachIndexed { index, title ->
                        val isSelected = selectedPage == index
                        val contentColor by animateColorAsState(
                            targetValue = if (isSelected) Color.White else inactiveColor,
                            animationSpec = tween(durationMillis = 180),
                            label = "bottomNavText"
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (!isSelected) {
                                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                        onSelectPage(index)
                                    }
                                }
                        ) {
                            when (val iconItem = tabIcons[index]) {
                                is ImageVector -> Icon(
                                    imageVector = iconItem,
                                    contentDescription = title,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                                is Int -> Icon(
                                    painter = painterResource(id = iconItem),
                                    contentDescription = title,
                                    tint = contentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = title,
                                fontFamily = sfProFontFamily,
                                fontSize = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Open PDF circular FAB beside the floating bar
        Surface(
            shape = CircleShape,
            color = PurePdfRed,
            shadowElevation = if (isDark) 12.dp else 8.dp,
            modifier = Modifier
                .size(58.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenPdfClick
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(id = R.drawable.newfile_icon),
                    contentDescription = "Open PDF",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun RecentTabContent(
    items: List<RecentPdf>,
    query: String,
    onQueryChange: (String) -> Unit,
    isGridView: Boolean,
    onViewToggle: (Boolean) -> Unit,
    showOnlyFavorites: Boolean,
    onToggleShowOnlyFavorites: (Boolean) -> Unit,
    onItemClick: (RecentPdf) -> Unit,
    onItemLongClick: (RecentPdf) -> Unit,
    onToggleFavorite: (RecentPdf) -> Unit,
    isDark: Boolean
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Recent",
            fontFamily = sfProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            letterSpacing = (-0.8).sp,
            color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111111),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
        )

        // Search bar
        RecentSearchBar(
            query = query,
            onQueryChange = onQueryChange
        )

        // Header Row (Always visible)
        RecentHeaderRow(
            isGridView = isGridView,
            onViewToggle = onViewToggle,
            showOnlyFavorites = showOnlyFavorites,
            onToggleShowOnlyFavorites = onToggleShowOnlyFavorites
        )

        // Content
        if (items.isEmpty() && query.isBlank()) {
            EmptyRecentState(
                showOnlyFavorites = showOnlyFavorites,
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 84.dp)
            )
        } else if (items.isEmpty()) {
            // Search produced no results
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 84.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No matching documents",
                    color = if (isDark) Color.LightGray else Color.Gray,
                    fontSize = 16.sp
                )
            }
        } else {
            RecentSection(
                items = items,
                isGridView = isGridView,
                onItemClick = onItemClick,
                onItemLongClick = onItemLongClick,
                onToggleFavorite = onToggleFavorite,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ── Top App Bar ──

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurePdfTopBar(onInfoClick: () -> Unit) {
    TopAppBar(
        title = {
            Text(
                text = "PurePdf",
                fontFamily = sfProFontFamily, // السطر ده اللي هيقلبها أيفون
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
        },
        navigationIcon = {
            Icon(
                painter = painterResource(id = R.drawable.danewicon),
                contentDescription = "PurePdf Logo",
                tint = Color.Unspecified,
                modifier = Modifier
                    .padding(start = 12.dp)
                    .size(32.dp)
            )
        },
        actions = {
            IconButton(onClick = onInfoClick) {
                Icon(
                    painter = painterResource(id = R.drawable.settings_svgrepo_com),
                    contentDescription = "Settings",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(28.dp)
                )
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface
        )
    )
}

// ── Search Bar ──

@Composable
private fun RecentSearchBar(
    query: String,
    onQueryChange: (String) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val cardColor = if (isDark) Color(0xFF1A1B1F) else Color(0xFFF2F2F5)
    val borderColor = if (isDark) Color(0xFF2B2D33) else Color(0xFFE2E2E7)
    val textColor = if (isDark) Color.White else Color.Black

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        textStyle = androidx.compose.ui.text.TextStyle(
            color = textColor,
            fontSize = 15.sp
        ),
        placeholder = {
            Text(
                "Search documents",
                color = if (isDark) Color(0xFF8E8E96) else Color.Gray,
                fontSize = 15.sp
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = PurePdfRed,
                modifier = Modifier.size(21.dp)
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear",
                        tint = if (isDark) Color(0xFF8E8E96) else Color.Gray,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else null,
        singleLine = true,
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = cardColor,
            unfocusedContainerColor = cardColor,
            focusedBorderColor = PurePdfRed,
            unfocusedBorderColor = borderColor,
            cursorColor = PurePdfRed
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

// ── Recently Viewed Section ──

@Composable
private fun RecentHeaderRow(
    isGridView: Boolean,
    onViewToggle: (Boolean) -> Unit,
    showOnlyFavorites: Boolean,
    onToggleShowOnlyFavorites: (Boolean) -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val iconTint = if (isDark) Color.White else Color.DarkGray

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Recently viewed",
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            color = if (isDark) Color.White else Color.DarkGray,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = { onToggleShowOnlyFavorites(!showOnlyFavorites) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = if (showOnlyFavorites) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Quick Favorite Filter",
                tint = if (showOnlyFavorites) PurePdfRed else iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(
            onClick = { onViewToggle(true) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Menu,
                contentDescription = "Grid View",
                tint = if (isGridView) PurePdfRed else iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        IconButton(
            onClick = { onViewToggle(false) },
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.List,
                contentDescription = "List View",
                tint = if (!isGridView) PurePdfRed else iconTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun RecentSection(
    items: List<RecentPdf>,
    isGridView: Boolean,
    onItemClick: (RecentPdf) -> Unit,
    onItemLongClick: (RecentPdf) -> Unit,
    onToggleFavorite: (RecentPdf) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val iconTint = if (isDark) Color.White else Color.DarkGray
    
    Column(modifier = modifier.fillMaxWidth()) {

        if (isGridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.uri }) { pdf ->
                    RecentItemCard(
                        pdf = pdf,
                        onClick = { onItemClick(pdf) },
                        onLongClick = { onItemLongClick(pdf) },
                        onToggleFavorite = { onToggleFavorite(pdf) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.uri }) { pdf ->
                    RecentListItemRow(
                        pdf = pdf,
                        onClick = { onItemClick(pdf) },
                        onLongClick = { onItemLongClick(pdf) },
                        onToggleFavorite = { onToggleFavorite(pdf) }
                    )
                }
            }
        }
    }
}

// ── Individual Card ──

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentItemCard(
    pdf: RecentPdf,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val cardColor = if (isDark) Color(0xFF18191D) else Color(0xFFF7F7F9)
    val borderColor = if (isDark) Color(0xFF282A30) else Color(0xFFE5E5EA)
    val textColor = if (isDark) Color.White else Color.Black
    val thumbBgColor = if (isDark) Color(0xFF23252C) else Color(0xFFECECF0)
    val view = LocalView.current

    val dateText = remember(pdf.timestamp) {
        val sdf = SimpleDateFormat("hh:mm a · MMM dd, yyyy", Locale.getDefault())
        sdf.format(Date(pdf.timestamp))
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                }
            )
    ) {
        Column {
            // Thumbnail placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .background(thumbBgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.pdffileinred),
                    contentDescription = "PDF Icon",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(44.dp)
                )
                IconButton(
                    onClick = {
                        view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                        onToggleFavorite()
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(32.dp)
                ) {
                    Icon(
                        imageVector = if (pdf.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = "Toggle Favorite",
                        tint = if (pdf.isFavorite) PurePdfRed else Color(0xFF8E8E96),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Info
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    text = pdf.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = dateText,
                    fontSize = 11.sp,
                    color = PurePdfRed.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ── Empty State ──

@Composable
private fun EmptyRecentState(showOnlyFavorites: Boolean, modifier: Modifier = Modifier) {
    val isDark = isSystemInDarkTheme()
    
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (showOnlyFavorites) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = PurePdfRed,
                    modifier = Modifier.size(80.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "No favorite files",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = if (isDark) Color.White else Color.DarkGray
                )
            } else {
                Icon(
                    painter = painterResource(id = R.drawable.pdffileinred),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(72.dp)
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "No recent files",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = if (isDark) Color.White else Color.DarkGray
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Tap the button to open a PDF",
                    fontSize = 14.sp,
                    color = if (isDark) Color.LightGray else Color.Gray,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ── File Info Dialog ──

@Composable
fun FileInfoDialog(
    pdf: RecentPdf,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val bgColor = if (isDark) Color(0xFF1E1E1E) else Color.White
    val textColor = if (isDark) Color.White else Color.Black
    val subTextColor = if (isDark) Color.LightGray else Color.Gray

    val fileInfo = remember(pdf.uri) { getFileInfo(context, pdf.uri) }
    val path = fileInfo.first
    val sizeStr = fileInfo.second

    val dateText = remember(pdf.timestamp) {
        val sdf = SimpleDateFormat("hh:mm a | MMM dd, yyyy", Locale.getDefault())
        sdf.format(Date(pdf.timestamp))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bgColor,
        title = {
            Text(
                text = "File Info",
                fontWeight = FontWeight.Bold,
                color = textColor
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                InfoRow("File Name", pdf.name, textColor, subTextColor)
                InfoRow("Size", sizeStr, textColor, subTextColor)
                InfoRow("Location", path, textColor, subTextColor)
                InfoRow("Last Accessed", dateText, textColor, subTextColor)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = PurePdfRed)
            }
        }
    )
}

@Composable
private fun InfoRow(label: String, value: String, textColor: Color, subTextColor: Color) {
    Column {
        Text(text = label, fontSize = 12.sp, color = subTextColor)
        Text(text = value, fontSize = 14.sp, color = textColor)
    }
}

private fun getFileInfo(context: android.content.Context, uriString: String): Pair<String, String> {
    val uri = Uri.parse(uriString)
    var size: Long = 0
    var path: String = uriString

    try {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
                }
            }
        } else if (uri.scheme == "file") {
            path = uri.path ?: uriString
            val file = java.io.File(path)
            if (file.exists()) size = file.length()
        }
    } catch (e: Exception) {}
    
    val sizeStr = if (size > 0) {
        val mb = size / (1024f * 1024f)
        String.format(Locale.US, "%.2f MB", mb)
    } else "Unknown Size"
    
    return Pair(path, sizeStr)
}

// ── List Item Row ──

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentListItemRow(
    pdf: RecentPdf,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val cardColor = if (isDark) Color(0xFF1E1E1E) else Color(0xFFF5F5F5)
    val textColor = if (isDark) Color.White else Color.Black
    val thumbBgColor = if (isDark) Color(0xFF2C2C2C) else Color(0xFFEEEEEE)
    val view = LocalView.current

    val dateText = remember(pdf.timestamp) {
        val sdf = SimpleDateFormat("hh:mm a | MMM dd, yyyy", Locale.getDefault())
        sdf.format(Date(pdf.timestamp))
    }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                }
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
        ) {
            // Thumbnail
            Box(
                modifier = Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(thumbBgColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.pdffileinred),
                    contentDescription = "PDF Icon",
                    tint = Color.Unspecified,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Info
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pdf.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = textColor
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = dateText,
                    fontSize = 12.sp,
                    color = PurePdfRed.copy(alpha = 0.7f)
                )
            }

            // Favoriting Icon
            IconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onToggleFavorite()
                }
            ) {
                Icon(
                    imageVector = if (pdf.isFavorite) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = "Toggle Favorite",
                    tint = if (pdf.isFavorite) PurePdfRed else Color.Gray,
                    modifier = Modifier.size(20.dp)
                )
            }

            // More Options Icon
            IconButton(
                onClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More Info",
                    tint = if (isDark) Color.LightGray else Color.Gray
                )
            }
        }
    }
}

// ── Tools Page ──

@Composable
private fun ToolsPage(
    onToolClick: (PdfTool) -> Unit,
    isDark: Boolean
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Tools",
            fontFamily = sfProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            letterSpacing = (-0.8).sp,
            color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111111),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
        )

        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            // Scan sits above the rest, across both columns
            item(key = PdfTool.Scan.name, span = { GridItemSpan(maxLineSpan) }) {
                ScanCard(
                    tool = PdfTool.Scan,
                    isDark = isDark,
                    onClick = { onToolClick(PdfTool.Scan) }
                )
            }
            items(PdfTool.entries.filter { it != PdfTool.Scan }, key = { it.name }) { tool ->
                ToolCard(
                    title = tool.title,
                    subtitle = tool.subtitle,
                    icon = tool.icon,
                    isDark = isDark,
                    onClick = { onToolClick(tool) }
                )
            }
        }
    }
}

// ── Scan Card ──

/** The wide card for Scan: the icon beside the words, shorter than the other cards. */
@Composable
private fun ScanCard(
    tool: PdfTool,
    isDark: Boolean,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = if (isDark) Color(0xFF1A1B1F) else Color(0xFFF6F6F9)),
        border = BorderStroke(1.dp, if (isDark) Color(0xFF282A30) else Color(0xFFE5E5EA)),
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // a plain red icon, like the other tools' cards
            Icon(
                imageVector = tool.icon,
                contentDescription = null,
                tint = PurePdfRed,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.width(18.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tool.title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 17.sp,
                    color = if (isDark) Color.White else Color(0xFF111111),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = tool.subtitle,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    color = if (isDark) Color(0xFF9E9EA6) else Color(0xFF6B6B73),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ── Tool Card ──

@Composable
private fun ToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isDark: Boolean,
    featured: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cardColor = when {
        featured -> PurePdfRed
        isDark -> Color(0xFF1A1B1F)
        else -> Color(0xFFF6F6F9)
    }
    val borderColor = when {
        featured -> Color.Transparent
        isDark -> Color(0xFF282A30)
        else -> Color(0xFFE5E5EA)
    }
    val textColor = when {
        featured -> Color.White
        isDark -> Color.White
        else -> Color(0xFF111111)
    }
    val subTextColor = when {
        featured -> Color.White.copy(alpha = 0.85f)
        isDark -> Color(0xFF9E9EA6)
        else -> Color(0xFF6B6B73)
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        border = if (featured) null else BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (featured) 4.dp else 0.dp),
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(148.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (featured) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = PurePdfRed,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = subTextColor,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ── Lists Manager (SharedPreferences persistence) ──

object ListsManager {
    private const val PREFS_NAME = "purepdf_lists"
    private const val KEY_LISTS = "user_lists"
    private const val KEY_LIST_FILES_PREFIX = "list_files_"

    fun getLists(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LISTS, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";;;")
    }

    fun addList(context: Context, name: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getLists(context).toMutableList()
        current.add(name)
        prefs.edit().putString(KEY_LISTS, current.joinToString(";;;")).apply()
    }

    fun deleteList(context: Context, name: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getLists(context).toMutableList()
        current.remove(name)
        prefs.edit()
            .putString(KEY_LISTS, current.joinToString(";;;"))
            .remove(KEY_LIST_FILES_PREFIX + name)
            .apply()
    }

    fun renameList(context: Context, oldName: String, newName: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getLists(context).toMutableList()
        val index = current.indexOf(oldName)
        if (index != -1) {
            current[index] = newName
            val files = prefs.getString(KEY_LIST_FILES_PREFIX + oldName, "")
            prefs.edit()
                .putString(KEY_LISTS, current.joinToString(";;;"))
                .remove(KEY_LIST_FILES_PREFIX + oldName)
                .putString(KEY_LIST_FILES_PREFIX + newName, files)
                .apply()
        }
    }

    fun getListFiles(context: Context, listName: String): List<ListPdfItem> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LIST_FILES_PREFIX + listName, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.split(";;;").mapNotNull { part ->
            val data = part.split("|")
            if (data.size >= 3) {
                ListPdfItem(data[0], data[1], data[2].toLongOrNull() ?: 0L)
            } else null
        }
    }

    fun addFileToList(context: Context, listName: String, uri: String, fileName: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getListFiles(context, listName).toMutableList()
        if (current.none { it.uri == uri }) {
            current.add(ListPdfItem(uri, fileName, System.currentTimeMillis()))
            val serialized = current.joinToString(";;;") { "${it.uri}|${it.name}|${it.timestamp}" }
            prefs.edit().putString(KEY_LIST_FILES_PREFIX + listName, serialized).apply()
        }
    }

    fun removeFileFromList(context: Context, listName: String, uri: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = getListFiles(context, listName).toMutableList()
        current.removeAll { it.uri == uri }
        val serialized = current.joinToString(";;;") { "${it.uri}|${it.name}|${it.timestamp}" }
        prefs.edit().putString(KEY_LIST_FILES_PREFIX + listName, serialized).apply()
    }
}

// ── Lists Tab Content ──

@Composable
private fun ListsTabContent(
    isDark: Boolean,
    onListClick: (String) -> Unit,
    onPickFiles: () -> Unit,
    pendingFiles: List<Uri>,
    onClearPendingFiles: () -> Unit
) {
    val context = LocalContext.current
    var lists by remember { mutableStateOf(ListsManager.getLists(context)) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var listActionsTarget by remember { mutableStateOf<String?>(null) }
    var listToRename by remember { mutableStateOf<String?>(null) }
    val bgColor = if (isDark) Color(0xFF1E1E1E) else Color.White
    val textColor = if (isDark) Color.White else Color.Black

    if (showCreateDialog) {
        CreateListDialog(
            onDismiss = {
                showCreateDialog = false
                onClearPendingFiles()
            },
            onConfirm = { name, fileUris ->
                ListsManager.addList(context, name)
                fileUris.forEach { uri ->
                    val fileName = getFileName(context, uri)
                    ListsManager.addFileToList(context, name, uri.toString(), fileName)
                }
                onClearPendingFiles()
                lists = ListsManager.getLists(context)
                showCreateDialog = false
            },
            onPickFiles = onPickFiles,
            pendingFiles = pendingFiles
        )
    }

    if (listActionsTarget != null) {
        val target = listActionsTarget!!
        AlertDialog(
            onDismissRequest = { listActionsTarget = null },
            containerColor = bgColor,
            title = {
                Text(target, fontWeight = FontWeight.Bold, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        onClick = {
                            listToRename = target
                            listActionsTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Rename", color = textColor, fontSize = 16.sp, modifier = Modifier.fillMaxWidth())
                    }
                    TextButton(
                        onClick = {
                            ListsManager.deleteList(context, target)
                            lists = ListsManager.getLists(context)
                            listActionsTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Delete", color = PurePdfRed, fontSize = 16.sp, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { listActionsTarget = null }) {
                    Text("Cancel", color = if (isDark) Color.LightGray else Color.Gray)
                }
            }
        )
    }

    if (listToRename != null) {
        var newName by remember { mutableStateOf(listToRename!!) }
        AlertDialog(
            onDismissRequest = { listToRename = null },
            containerColor = bgColor,
            title = {
                Text("Rename List", fontWeight = FontWeight.Bold, color = textColor)
            },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurePdfRed,
                        focusedLabelColor = PurePdfRed,
                        cursorColor = PurePdfRed,
                        focusedTextColor = textColor,
                        unfocusedTextColor = textColor
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newName.trim()
                    if (name.isNotBlank()) {
                        ListsManager.renameList(context, listToRename!!, name)
                        lists = ListsManager.getLists(context)
                    }
                    listToRename = null
                }) {
                    Text("Rename", color = PurePdfRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { listToRename = null }) {
                    Text("Cancel", color = if (isDark) Color.LightGray else Color.Gray)
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Lists",
            fontFamily = sfProFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 40.sp,
            lineHeight = 46.sp,
            letterSpacing = (-0.8).sp,
            color = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111111),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
        )

        if (lists.isEmpty()) {
            // Empty state – centered large dashed folder card ("New List")
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = 84.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyNewListFolderCard(
                    isDark = isDark,
                    onClick = { showCreateDialog = true }
                )
            }
        } else {
            // Grid of folder cards
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(lists.size) { index ->
                    ListFolderCard(
                        name = lists[index],
                        isDark = isDark,
                        onClick = { onListClick(lists[index]) },
                        onLongClick = { listActionsTarget = lists[index] }
                    )
                }
                // "+" card at the end to create more lists
                item {
                    AddListCard(onClick = { showCreateDialog = true }, isDark = isDark)
                }
            }
        }
    }
}

@Composable
private fun EmptyNewListFolderCard(
    isDark: Boolean,
    onClick: () -> Unit
) {
    val folderColor = if (isDark) Color(0xFF1A1C22) else Color(0xFFF0F0F4)
    val borderColor = PurePdfRed.copy(alpha = 0.85f)
    val paperColor = if (isDark) Color(0xFFF5F5F5) else Color.White
    val foldColor = if (isDark) Color(0xFFC8C8CE) else Color(0xFFDCDCE2)
    val titleColor = if (isDark) Color.White else Color(0xFF111111)
    val subTextColor = if (isDark) Color(0xFF9E9EA6) else Color(0xFF6B6B73)

    Box(
        modifier = Modifier
            .width(276.dp)
            .aspectRatio(1.06f)
            .clip(RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        // Paper layer peeking out from behind the folder
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .fillMaxHeight(0.84f)
                .align(Alignment.TopCenter)
                .padding(top = 6.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val r = 14.dp.toPx()
                val fold = 34.dp.toPx()

                val paperPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(r, 0f)
                    lineTo(w - fold, 0f)
                    lineTo(w, fold)
                    lineTo(w, h - r)
                    quadraticTo(w, h, w - r, h)
                    lineTo(r, h)
                    quadraticTo(0f, h, 0f, h - r)
                    lineTo(0f, r)
                    quadraticTo(0f, 0f, r, 0f)
                    close()
                }
                drawPath(paperPath, paperColor)

                val foldPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w - fold, 0f)
                    lineTo(w - fold, fold - r / 2)
                    quadraticTo(w - fold, fold, w - fold + r / 2, fold)
                    lineTo(w, fold)
                    close()
                }
                drawPath(foldPath, foldColor)
            }
        }

        // Folder body with red dashed outline
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 34.dp, start = 2.dp, end = 2.dp, bottom = 2.dp)
        ) {
            val w = size.width
            val h = size.height
            val r = 20.dp.toPx()
            val tabW = w * 0.42f
            val tabH = h * 0.19f

            val folderPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                lineTo(tabW - r, 0f)
                cubicTo(tabW, 0f, tabW, tabH, tabW + r, tabH)
                lineTo(w - r, tabH)
                quadraticTo(w, tabH, w, tabH + r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                close()
            }
            drawPath(path = folderPath, color = folderColor)
            drawPath(
                path = folderPath,
                color = borderColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(16f, 14f))
                )
            )
        }

        // Centered "+", "New List", and subtitle inside the folder body
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 56.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "New List",
                tint = PurePdfRed,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "New List",
                fontFamily = sfProFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = titleColor
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Tap to create a collection",
                fontSize = 13.sp,
                color = subTextColor,
                textAlign = TextAlign.Center
            )
        }
    }
}

// ── Folder-style Card ──

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListFolderCard(name: String, isDark: Boolean, onClick: () -> Unit = {}, onLongClick: () -> Unit) {
    val folderColor = if (isDark) Color(0xFF2C2C2C) else Color(0xFFE8E8E8)
    val borderColor = PurePdfRed
    val textColor = if (isDark) Color.White else Color.Black
    val paperColor = if (isDark) Color(0xFFF5F5F5) else Color.White
    val foldColor = if (isDark) Color(0xFFCCCCCC) else Color(0xFFE0E0E0)
    val view = LocalView.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.1f)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onLongClick()
                }
            )
    ) {
        // Paper Layer
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .fillMaxHeight(0.85f)
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val r = 12.dp.toPx()
                val fold = 24.dp.toPx()

                val paperPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(r, 0f)
                    lineTo(w - fold, 0f)
                    lineTo(w, fold)
                    lineTo(w, h - r)
                    quadraticBezierTo(w, h, w - r, h)
                    lineTo(r, h)
                    quadraticBezierTo(0f, h, 0f, h - r)
                    lineTo(0f, r)
                    quadraticBezierTo(0f, 0f, r, 0f)
                    close()
                }
                drawPath(paperPath, paperColor)

                val foldPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w - fold, 0f)
                    lineTo(w - fold, fold - r / 2)
                    quadraticBezierTo(w - fold, fold, w - fold + r / 2, fold)
                    lineTo(w, fold)
                    close()
                }
                drawPath(foldPath, foldColor)
            }
        }

        // Folder Layer
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 32.dp, start = 1.dp, end = 1.dp, bottom = 1.dp)
        ) {
            val w = size.width
            val h = size.height
            val r = 16.dp.toPx()
            val tabW = w * 0.45f
            val tabH = h * 0.2f

            val folderPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, r)
                quadraticBezierTo(0f, 0f, r, 0f)
                lineTo(tabW - r, 0f)
                cubicTo(tabW, 0f, tabW, tabH, tabW + r, tabH)
                lineTo(w - r, tabH)
                quadraticBezierTo(w, tabH, w, tabH + r)
                lineTo(w, h - r)
                quadraticBezierTo(w, h, w - r, h)
                lineTo(r, h)
                quadraticBezierTo(0f, h, 0f, h - r)
                close()
            }
            drawPath(path = folderPath, color = folderColor)
            drawPath(
                path = folderPath,
                color = borderColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )
        }

        // Folder name
        Text(
            text = name,
            color = textColor,
            fontFamily = sfProFontFamily,
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp, start = 16.dp, end = 16.dp)
        )
    }
}

// ── "+" card to add more lists ──

@Composable
private fun AddListCard(onClick: () -> Unit, isDark: Boolean) {
    val folderColor = if (isDark) Color(0xFF2C2C2C) else Color(0xFFE8E8E8)
    val borderColor = PurePdfRed.copy(alpha = 0.5f)
    val paperColor = if (isDark) Color(0xFFF5F5F5) else Color.White
    val foldColor = if (isDark) Color(0xFFCCCCCC) else Color(0xFFE0E0E0)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1.1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        // Paper Layer
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .fillMaxHeight(0.85f)
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val r = 12.dp.toPx()
                val fold = 24.dp.toPx()

                val paperPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(r, 0f)
                    lineTo(w - fold, 0f)
                    lineTo(w, fold)
                    lineTo(w, h - r)
                    quadraticBezierTo(w, h, w - r, h)
                    lineTo(r, h)
                    quadraticBezierTo(0f, h, 0f, h - r)
                    lineTo(0f, r)
                    quadraticBezierTo(0f, 0f, r, 0f)
                    close()
                }
                drawPath(paperPath, paperColor)

                val foldPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w - fold, 0f)
                    lineTo(w - fold, fold - r / 2)
                    quadraticBezierTo(w - fold, fold, w - fold + r / 2, fold)
                    lineTo(w, fold)
                    close()
                }
                drawPath(foldPath, foldColor)
            }
        }

        // Folder Layer
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 32.dp, start = 1.dp, end = 1.dp, bottom = 1.dp)
        ) {
            val w = size.width
            val h = size.height
            val r = 16.dp.toPx()
            val tabW = w * 0.45f
            val tabH = h * 0.2f

            val folderPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, r)
                quadraticBezierTo(0f, 0f, r, 0f)
                lineTo(tabW - r, 0f)
                cubicTo(tabW, 0f, tabW, tabH, tabW + r, tabH)
                lineTo(w - r, tabH)
                quadraticBezierTo(w, tabH, w, tabH + r)
                lineTo(w, h - r)
                quadraticBezierTo(w, h, w - r, h)
                lineTo(r, h)
                quadraticBezierTo(0f, h, 0f, h - r)
                close()
            }
            drawPath(path = folderPath, color = folderColor)
            drawPath(
                path = folderPath,
                color = borderColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(15f, 15f))
                )
            )
        }

        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "Add List",
            tint = PurePdfRed,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 24.dp)
                .size(40.dp)
        )
    }
}

// ── Create List Dialog ──

@Composable
private fun CreateListDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, List<Uri>) -> Unit,
    onPickFiles: () -> Unit,
    pendingFiles: List<Uri>
) {
    var listName by remember { mutableStateOf("") }
    val isDark = isSystemInDarkTheme()
    val bgColor = if (isDark) Color(0xFF1E1E1E) else Color.White
    val textColor = if (isDark) Color.White else Color.Black
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bgColor,
        title = {
            Text(
                text = "Create New List",
                fontWeight = FontWeight.Bold,
                color = textColor
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = listName,
                    onValueChange = { listName = it },
                    label = { Text("List name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PurePdfRed,
                        focusedLabelColor = PurePdfRed,
                        cursorColor = PurePdfRed,
                        focusedTextColor = textColor,
                        unfocusedTextColor = textColor
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onPickFiles,
                    border = BorderStroke(1.dp, PurePdfRed),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Choose Files",
                        tint = PurePdfRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (pendingFiles.isEmpty()) "Choose Files"
                               else "${pendingFiles.size} file${if (pendingFiles.size > 1) "s" else ""} selected",
                        color = PurePdfRed
                    )
                }
                if (pendingFiles.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    pendingFiles.forEach { uri ->
                        val fileName = remember(uri) { getFileName(context, uri) }
                        Text(
                            text = "\u2022 $fileName",
                            fontSize = 12.sp,
                            color = if (isDark) Color.LightGray else Color.Gray,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 8.dp, top = 2.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val name = listName.trim()
                    if (name.isNotBlank()) onConfirm(name, pendingFiles)
                }
            ) {
                Text("Create", color = PurePdfRed, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = if (isDark) Color.LightGray else Color.Gray)
            }
        }
    )
}
