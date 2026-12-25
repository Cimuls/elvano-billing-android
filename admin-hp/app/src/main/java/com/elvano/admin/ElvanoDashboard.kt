package com.elvano.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

private val ElvanoBackground = Color(0xFF080B12)
private val ElvanoSurface = Color(0xFF111827)
private val ElvanoSurfaceRaised = Color(0xFF172235)
private val ElvanoBorder = Color(0xFF263449)
private val ElvanoBlue = Color(0xFF168BFF)
private val ElvanoLime = Color(0xFFB7F34A)
private val ElvanoOrange = Color(0xFFFF8733)
private val ElvanoRed = Color(0xFFFF5263)
private val ElvanoText = Color(0xFFF4F7FC)
private val ElvanoMuted = Color(0xFF94A3B8)

@Composable
fun ElvanoDashboard(
    units: List<UnitState>,
    revision: Int,
    income: String,
    serverAddress: String,
    onHistory: () -> Unit,
    onChangePin: () -> Unit,
    onOpeningMessage: () -> Unit,
    onClosingMessage: () -> Unit,
    onAlert: () -> Unit,
    onOverlay: () -> Unit,
    onStart: (UnitState) -> Unit,
    onPause: (UnitState) -> Unit,
    onAddTime: (UnitState) -> Unit,
    onStop: (UnitState) -> Unit,
    priceFor: (UnitState) -> String
) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ElvanoBlue,
            secondary = ElvanoLime,
            background = ElvanoBackground,
            surface = ElvanoSurface,
            onPrimary = Color.White,
            onBackground = ElvanoText,
            onSurface = ElvanoText
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ElvanoBackground)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "ELVANO STATION",
                        color = ElvanoText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                    Text(
                        "BILLING CONTROL CENTER",
                        color = ElvanoMuted,
                        fontSize = 10.sp,
                        letterSpacing = 1.4.sp
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).background(ElvanoLime, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text("SERVER AKTIF", color = ElvanoLime, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(serverAddress, color = ElvanoMuted, fontSize = 10.sp)
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryCard(
                    modifier = Modifier.weight(1f),
                    label = "PENDAPATAN HARI INI",
                    value = income,
                    accent = ElvanoLime
                )
                SummaryCard(
                    modifier = Modifier.weight(1f),
                    label = "UNIT BERJALAN",
                    value = "${units.count { it.isRunning }} / ${units.size}",
                    accent = ElvanoBlue
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MONITOR UNIT", color = ElvanoText, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                Spacer(Modifier.weight(1f))
                Text("6 PERANGKAT", color = ElvanoMuted, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 285.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(units, key = { it.id }) { unit ->
                    UnitControlCard(
                        unit = unit,
                        price = priceFor(unit),
                        onStart = { onStart(unit) },
                        onPause = { onPause(unit) },
                        onAddTime = { onAddTime(unit) },
                        onStop = { onStop(unit) }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickAction("RIWAYAT", onHistory)
                QuickAction("UBAH PIN", onChangePin)
                QuickAction("PESAN BUKA", onOpeningMessage)
                QuickAction("PESAN TUTUP", onClosingMessage)
                QuickAction("PERINGATAN", onAlert)
                QuickAction("OVERLAY TV", onOverlay)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SummaryCard(
    modifier: Modifier,
    label: String,
    value: String,
    accent: Color
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ElvanoSurface),
        border = androidx.compose.foundation.BorderStroke(1.dp, ElvanoBorder)
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, color = ElvanoMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .5.sp)
            Spacer(Modifier.height(8.dp))
            Text(
                value,
                color = accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun UnitControlCard(
    unit: UnitState,
    price: String,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onAddTime: () -> Unit,
    onStop: () -> Unit
) {
    val statusColor = when {
        !unit.isOnline -> ElvanoRed
        unit.isPaused -> ElvanoOrange
        unit.isRunning -> ElvanoLime
        else -> ElvanoMuted
    }
    val statusText = when {
        unit.isPaused -> "DIJEDA"
        unit.isRunning -> "BERMAIN"
        else -> "TERSEDIA"
    }
    val seconds = unit.remainingSec.coerceAtLeast(0L)
    val timer = String.format(
        Locale.US, "%02d:%02d:%02d",
        seconds / 3600L, (seconds % 3600L) / 60L, seconds % 60L
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = ElvanoSurface),
        border = androidx.compose.foundation.BorderStroke(
            width = 1.dp,
            color = if (unit.isRunning) statusColor.copy(alpha = .45f) else ElvanoBorder
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "UNIT ${unit.id.toString().padStart(2, '0')}",
                        color = ElvanoText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(unit.label, color = ElvanoMuted, fontSize = 11.sp)
                }
                StatusPill(statusText, statusColor)
            }

            Spacer(Modifier.height(14.dp))
            Text(
                timer,
                color = if (unit.isRunning) ElvanoLime else ElvanoText,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(5.dp))
            Text(
                when {
                    unit.isPaused -> "${unit.customerName} • sesi dijeda"
                    unit.isRunning -> "Pelanggan: ${unit.customerName}"
                    else -> "Siap menerima pelanggan"
                },
                color = ElvanoMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text("Biaya: $price", color = ElvanoLime, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)

            if (!unit.isOnline) {
                Spacer(Modifier.height(8.dp))
                Text(
                    if (unit.isRunning) "TV terputus • timer kasir tetap berjalan" else "TV offline • periksa koneksi",
                    color = ElvanoRed,
                    fontSize = 10.sp
                )
            }

            Spacer(Modifier.height(14.dp))
            if (!unit.isRunning) {
                Button(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElvanoBlue)
                ) {
                    Text("MULAI SEWA", fontWeight = FontWeight.Bold)
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onAddTime,
                        modifier = Modifier.weight(1.2f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ElvanoBlue)
                    ) {
                        Text("+15 MENIT", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onPause,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, ElvanoBorder)
                    ) {
                        Text(if (unit.isPaused) "LANJUT" else "PAUSE", color = ElvanoText, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onStop,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, ElvanoRed.copy(alpha = .7f))
                ) {
                    Text("AKHIRI SESI", color = ElvanoRed, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, color: Color) {
    Surface(color = color.copy(alpha = .13f), shape = RoundedCornerShape(50)) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(6.dp).background(color, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(label, color = color, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun QuickAction(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, ElvanoBorder),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 9.dp)
    ) {
        Text(label, color = ElvanoMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
