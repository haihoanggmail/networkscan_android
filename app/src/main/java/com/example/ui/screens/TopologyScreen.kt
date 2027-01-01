package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.R
import com.example.core.TopoNodeData
import com.example.core.TopoRole
import com.example.core.TopologyBuilder
import com.example.model.DeviceInfo
import com.example.ui.theme.HachihiColors
import com.example.viewmodel.MainUiState
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

private fun nodeColor(node: TopoNodeData): Color = when (node.role) {
    TopoRole.INTERNET -> HachihiColors.Accent
    TopoRole.PRIMARY_ROUTER -> HachihiColors.Success
    TopoRole.SUB_ROUTER -> HachihiColors.Purple
    TopoRole.DEVICE -> deviceTypeColor(node.device?.deviceType.orEmpty())
}

@Composable
fun TopologyScreen(
    state: MainUiState,
    onDeviceClick: (DeviceInfo) -> Unit,
    onRefreshHops: () -> Unit = {},
    onSelectPrimaryRouter: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var invertHierarchy by remember { mutableStateOf(false) }
    var horizontalLeft by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var showPrimaryMenu by remember { mutableStateOf(false) }

    val internetLabel = stringResource(R.string.topo_internet)
    val primaryPrefix = stringResource(R.string.topo_primary_prefix)
    val subPrefix = stringResource(R.string.topo_sub_prefix)
    val unknownLabel = stringResource(R.string.label_unknown)

    val graph = remember(
        state.lanDevices,
        state.netContext.gatewayIp,
        state.localHops,
        state.settings.manualPrimaryRouterIp,
        invertHierarchy,
        horizontalLeft,
        internetLabel,
        primaryPrefix,
        subPrefix,
        unknownLabel
    ) {
        TopologyBuilder.buildTopologyNodes(
            devices = state.lanDevices,
            gatewayIp = state.netContext.gatewayIp,
            hops = state.localHops,
            manualPrimaryIp = state.settings.manualPrimaryRouterIp,
            invert = invertHierarchy,
            horizontal = horizontalLeft,
            internetLabel = internetLabel,
            primaryTitlePrefix = primaryPrefix,
            subTitlePrefix = subPrefix,
            unknownBrandLabel = unknownLabel
        )
    }

    val nodes = graph.nodes

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HachihiCard {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                FilterChip(
                    selected = invertHierarchy,
                    onClick = { invertHierarchy = !invertHierarchy },
                    leadingIcon = { Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.topo_invert)) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                FilterChip(
                    selected = horizontalLeft,
                    onClick = { horizontalLeft = !horizontalLeft },
                    leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(stringResource(R.string.topo_router_left)) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
                Box {
                    OutlinedButton(
                        onClick = { showPrimaryMenu = true },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("topology_primary_picker")
                    ) {
                        Icon(Icons.Filled.Router, contentDescription = stringResource(R.string.topo_manual_router), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(state.settings.manualPrimaryRouterIp.ifBlank { stringResource(R.string.topo_manual_router) })
                    }
                    DropdownMenu(expanded = showPrimaryMenu, onDismissRequest = { showPrimaryMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.topo_manual_auto)) },
                            onClick = {
                                showPrimaryMenu = false
                                onSelectPrimaryRouter("")
                            }
                        )
                        val candidates = (state.localHops + listOf(state.netContext.gatewayIp) + state.lanDevices.map { it.ipAddress })
                            .filter { it.isNotBlank() }
                            .distinct()
                        candidates.forEach { ip ->
                            DropdownMenuItem(
                                text = { Text(ip) },
                                onClick = {
                                    showPrimaryMenu = false
                                    onSelectPrimaryRouter(ip)
                                }
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = {
                        zoom = 1f
                        pan = Offset.Zero
                        onRefreshHops()
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("topology_reset_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.topo_reset), modifier = Modifier.size(16.dp))
                }
                OutlinedButton(
                    onClick = { exportTopologyPng(context, nodes) },
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("topology_export_png_button")
                ) {
                    Icon(Icons.Filled.Image, contentDescription = stringResource(R.string.topo_export_png), modifier = Modifier.size(16.dp))
                }
            }
            Text(
                stringResource(R.string.topo_hint, String.format(Locale.US, "%.1fx", zoom), graph.routerChain.size),
                style = MaterialTheme.typography.labelSmall,
                color = HachihiColors.TextMuted
            )
            if (state.upstreamProbed && !graph.upstreamDetected && state.settings.manualPrimaryRouterIp.isBlank()) {
                Text(
                    stringResource(R.string.topo_upstream_unknown),
                    style = MaterialTheme.typography.labelSmall,
                    color = HachihiColors.Warning
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(HachihiColors.Deep)
                .pointerInput(Unit) {
                    detectTransformGestures { _, panDelta, zoomChange, _ ->
                        zoom = (zoom * zoomChange).coerceIn(0.35f, 2.8f)
                        pan += panDelta
                    }
                }
                .pointerInput(nodes, zoom, pan) {
                    detectTapGestures { tap ->
                        val cw = size.width.toFloat()
                        val ch = size.height.toFloat()
                        val worldTap = Offset(
                            (tap.x - cw / 2f - pan.x) / zoom,
                            (tap.y - ch / 2f - pan.y) / zoom
                        )
                        val hit = nodes.firstOrNull { n ->
                            n.role != TopoRole.INTERNET &&
                                kotlin.math.abs(worldTap.x - n.x) <= 84f &&
                                kotlin.math.abs(worldTap.y - n.y) <= 36f
                        }
                        hit?.device?.let(onDeviceClick)
                    }
                }
        ) {
            if (nodes.isEmpty()) {
                Text(
                    stringResource(R.string.topo_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = HachihiColors.TextMuted,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f + pan.x
                    val cy = size.height / 2f + pan.y
                    val byId = nodes.associateBy { it.id }

                    // Grid
                    val step = 64f * zoom
                    if (step >= 16f) {
                        var gx = cx % step
                        while (gx < size.width) {
                            drawLine(HachihiColors.Border.copy(alpha = 0.25f), Offset(gx, 0f), Offset(gx, size.height))
                            gx += step
                        }
                        var gy = cy % step
                        while (gy < size.height) {
                            drawLine(HachihiColors.Border.copy(alpha = 0.25f), Offset(0f, gy), Offset(size.width, gy))
                            gy += step
                        }
                    }

                    // Multi-tier Bezier edges
                    for (n in nodes) {
                        val p = n.parentId?.let { byId[it] } ?: continue
                        val sx = cx + p.x * zoom
                        val sy = cy + p.y * zoom
                        val ex = cx + n.x * zoom
                        val ey = cy + n.y * zoom
                        val col = nodeColor(n)
                        val path = Path().apply {
                            moveTo(sx, sy)
                            if (horizontalLeft) {
                                val midX = (sx + ex) / 2f
                                cubicTo(midX, sy, midX, ey, ex, ey)
                            } else {
                                val midY = (sy + ey) / 2f
                                cubicTo(sx, midY, ex, midY, ex, ey)
                            }
                        }
                        drawPath(path, color = col.copy(alpha = 0.6f), style = Stroke(width = 2.2f * zoom))
                    }

                    // Draw node boxes with wrapped StaticLayout labels so long names stay inside box
                    val bw = 164f * zoom
                    val bh = 68f * zoom
                    val titlePaint = TextPaint().apply {
                        isAntiAlias = true
                        color = android.graphics.Color.WHITE
                        textSize = 22f * zoom.coerceIn(0.6f, 1.5f)
                        isFakeBoldText = true
                    }
                    val subPaint = TextPaint().apply {
                        isAntiAlias = true
                        color = android.graphics.Color.parseColor("#CBD5E1")
                        textSize = 18f * zoom.coerceIn(0.6f, 1.5f)
                    }

                    val nc = drawContext.canvas.nativeCanvas
                    for (n in nodes) {
                        val nx = cx + n.x * zoom
                        val ny = cy + n.y * zoom
                        val col = nodeColor(n)

                        drawRoundRect(
                            color = HachihiColors.Panel,
                            topLeft = Offset(nx - bw / 2f, ny - bh / 2f),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(12f * zoom, 12f * zoom)
                        )
                        drawRoundRect(
                            color = col,
                            topLeft = Offset(nx - bw / 2f, ny - bh / 2f),
                            size = Size(bw, bh),
                            cornerRadius = CornerRadius(12f * zoom, 12f * zoom),
                            style = Stroke(width = 2.4f * zoom)
                        )

                        val innerWidth = (bw - 14f * zoom).toInt().coerceAtLeast(24)
                        val titleLayout = StaticLayout.Builder
                            .obtain(n.label, 0, n.label.length, titlePaint, innerWidth)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .setMaxLines(2)
                            .setEllipsize(android.text.TextUtils.TruncateAt.END)
                            .build()
                        val subLayout = StaticLayout.Builder
                            .obtain(n.sub, 0, n.sub.length, subPaint, innerWidth)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .setMaxLines(1)
                            .setEllipsize(android.text.TextUtils.TruncateAt.END)
                            .build()

                        val totalH = titleLayout.height + subLayout.height + 2f * zoom
                        val topY = ny - totalH / 2f
                        nc.save()
                        nc.translate(nx - innerWidth / 2f, topY)
                        titleLayout.draw(nc)
                        nc.translate(0f, titleLayout.height + 2f * zoom)
                        subLayout.draw(nc)
                        nc.restore()
                    }
                }
            }
        }
    }
}

private fun exportTopologyPng(context: Context, nodes: List<TopoNodeData>) {
    if (nodes.isEmpty()) return
    try {
        val bw = 170f
        val bh = 72f
        val margin = 90f
        val minX = nodes.minOf { it.x } - bw / 2f - margin
        val maxX = nodes.maxOf { it.x } + bw / 2f + margin
        val minY = nodes.minOf { it.y } - bh / 2f - margin
        val maxY = nodes.maxOf { it.y } + bh / 2f + margin

        val w = (maxX - minX).toInt().coerceIn(900, 3200)
        val h = (maxY - minY).toInt().coerceIn(650, 2600)
        val scale = minOf(w / (maxX - minX).coerceAtLeast(1f), h / (maxY - minY).coerceAtLeast(1f))
        val offsetX = (w - (maxX - minX) * scale) / 2f - minX * scale
        val offsetY = (h - (maxY - minY) * scale) / 2f - minY * scale

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.parseColor("#0B1120"))

        val edgePaint = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeWidth = 3f * scale
        }
        val boxPaint = Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#1E293B")
            style = Paint.Style.FILL
        }
        val titlePaint = TextPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = 20f * scale
            isFakeBoldText = true
        }
        val subPaint = TextPaint().apply {
            isAntiAlias = true
            color = android.graphics.Color.parseColor("#CBD5E1")
            textSize = 16f * scale
        }

        val byId = nodes.associateBy { it.id }
        for (n in nodes) {
            val p = n.parentId?.let { byId[it] } ?: continue
            edgePaint.color = nodeColor(n).toArgb()
            val sx = p.x * scale + offsetX
            val sy = p.y * scale + offsetY
            val ex = n.x * scale + offsetX
            val ey = n.y * scale + offsetY
            val midY = (sy + ey) / 2f
            val path = AndroidPath().apply {
                moveTo(sx, sy)
                cubicTo(sx, midY, ex, midY, ex, ey)
            }
            c.drawPath(path, edgePaint)
        }
        for (n in nodes) {
            val nx = n.x * scale + offsetX
            val ny = n.y * scale + offsetY
            val sbw = bw * scale
            val sbh = bh * scale
            edgePaint.color = nodeColor(n).toArgb()
            c.drawRoundRect(nx - sbw / 2f, ny - sbh / 2f, nx + sbw / 2f, ny + sbh / 2f, 12f * scale, 12f * scale, boxPaint)
            c.drawRoundRect(nx - sbw / 2f, ny - sbh / 2f, nx + sbw / 2f, ny + sbh / 2f, 12f * scale, 12f * scale, edgePaint)

            val inner = (sbw - 14f * scale).toInt().coerceAtLeast(24)
            val tLayout = StaticLayout.Builder.obtain(n.label, 0, n.label.length, titlePaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            val sLayout = StaticLayout.Builder.obtain(n.sub, 0, n.sub.length, subPaint, inner)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .setEllipsize(android.text.TextUtils.TruncateAt.END)
                .build()
            val th = tLayout.height + sLayout.height + 2f
            c.save()
            c.translate(nx - inner / 2f, ny - th / 2f)
            tLayout.draw(c)
            c.translate(0f, tLayout.height + 2f)
            sLayout.draw(c)
            c.restore()
        }

        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "topology_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.topo_share_png)))
    } catch (_: Exception) {
    }
}
