package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.qr.QrEncoder
import com.example.core.safety.PermitPdfGenerator
import com.example.data.EquipmentRecord
import com.example.data.PlantDataset
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun QrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier
) {
    val matrix = remember(payload) {
        runCatching { QrEncoder.encode(payload) }.getOrNull()
    }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(6.dp))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (matrix == null) {
            Icon(Icons.Default.QrCode2, contentDescription = "QR unavailable", tint = Color(0xFF0F172A))
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val n = matrix.size
                val cell = minOf(size.width, size.height) / n
                val ox = (size.width - cell * n) / 2f
                val oy = (size.height - cell * n) / 2f
                drawRect(Color.White, Offset.Zero, size)
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        if (matrix[r][c]) {
                            drawRect(
                                color = Color(0xFF0F172A),
                                topLeft = Offset(ox + c * cell, oy + r * cell),
                                size = Size(cell + 0.5f, cell + 0.5f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QrSignageScreen(
    dataset: PlantDataset,
    equipmentRows: List<EquipmentRecord>,
    onOpenZone: (Int) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0 = Zones, 1 = Equipment

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("رموز QR والطباعة الميدانية", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Button(
                        onClick = {
                            runCatching {
                                val file = PermitPdfGenerator.generateQrSignageSheet(context, dataset.zones)
                                PermitPdfGenerator.sharePdf(context, file, "DGS ZME QR Signage Sheet")
                            }.onFailure { onShowMessage("تعذّر إنشاء صفحة الطباعة: ${it.message}") }
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("qr_print_sheet_btn")
                    ) {
                        Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("طباعة اللوحات PDF")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = mode == 0,
                        onClick = { mode = 0 },
                        label = { Text("المناطق (${dataset.zones.size})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    FilterChip(
                        selected = mode == 1,
                        onClick = { mode = 1 },
                        label = { Text("المعدات (${equipmentRows.count { !it.isDeleted }})") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        if (mode == 0) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(dataset.zones, key = { it.id }) { z ->
                    Card(
                        onClick = { onOpenZone(z.id) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QrCodeCanvas(
                                payload = "dgszme://zone/${z.id}",
                                modifier = Modifier.size(116.dp)
                            )
                            Text("المنطقة ${z.id}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(
                                z.nameAr,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "dgszme://zone/${z.id}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        } else {
            val activeEq = remember(equipmentRows) { equipmentRows.filter { !it.isDeleted }.take(60) }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 156.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(activeEq, key = { "${it.pos}_${it.tag}_${it.addedIdx}" }) { eq ->
                    Card(
                        onClick = { onOpenZone(eq.areaId) },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            QrCodeCanvas(
                                payload = "dgszme://zone/${eq.areaId}?pos=${eq.pos}",
                                modifier = Modifier.size(106.dp)
                            )
                            Text(
                                eq.tag.take(20),
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMonoFontFamily, fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text("POS ${eq.pos} · منطقة ${eq.areaId}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}
