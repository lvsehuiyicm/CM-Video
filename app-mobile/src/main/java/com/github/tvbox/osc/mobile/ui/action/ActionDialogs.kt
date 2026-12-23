package com.github.tvbox.osc.mobile.ui.action

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.github.tvbox.osc.mobile.data.action.ActionDialogState
import com.github.tvbox.osc.mobile.data.action.MobileActionHandler
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.min

@Composable
fun ActionDialogHost() {
    val state by MobileActionHandler.dialog.collectAsStateWithLifecycle()
    state?.let { ActionDialogView(it) }
}

@Composable
private fun ActionDialogView(state: ActionDialogState) {
    when (state.type) {
        "multiInput", "multiInputX" -> MultiInputDialog(state)
        "menu" -> MenuDialog(state)
        "select" -> SelectDialog(state)
        "msgbox" -> MsgBoxDialog(state)
        else -> InputDialog(state)
    }
}

@Composable
private fun InputDialog(state: ActionDialogState) {
    val config = state.config
    val title = config.str("title").ifEmpty { "输入" }
    val tip = config.str("tip").ifEmpty { "请输入" }
    val message = config.str("msg")
    val imageUrl = config.str("imageUrl")
    val qrcode = config.str("qrcode")
    val button = config.int("button", 2)
    val msgType = config.str("msgType")
    val inputId = config.str("id").ifEmpty { "value" }
    val canceledOnTouchOutside = config.bool("canceledOnTouchOutside", true)
    val options = parseSelectData(config.str("selectData"))
    var text by remember(state.id) { mutableStateOf(config.str("value")) }
    var selectedName by remember(state.id) { mutableStateOf(options.firstOrNull { it.value == config.str("value") }?.name.orEmpty()) }
    var selectOpen by remember(state.id) { mutableStateOf(false) }

    LaunchedEffect(state.id) { MobileActionHandler.startPolling(state.id) }

    AlertDialog(
        onDismissRequest = {
            if (canceledOnTouchOutside) MobileActionHandler.cancel(state.id)
        },
        title = { Text(title) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (imageUrl.isNotEmpty()) {
                    AsyncImage(
                        model = actionImageModel(imageUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(config.double("imageHeight", 200.0).toInt().coerceIn(120, 300).dp)
                            .padding(bottom = 12.dp),
                    )
                }
                if (qrcode.isNotEmpty()) {
                    QrCodeView(
                        data = qrcode,
                        size = config.double("qrcodeSize", 300.0).toInt().coerceIn(180, 260),
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp),
                    )
                }
                if (message.isNotEmpty()) {
                    Text(
                        text = message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (msgType == "long_text") {
                                    Modifier
                                        .height(config.double("height", 200.0).toInt().coerceIn(120, 320).dp)
                                        .verticalScroll(rememberScrollState())
                                } else Modifier,
                            )
                            .padding(bottom = 12.dp),
                    )
                }
                if (options.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { selectOpen = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(selectedName.ifEmpty { "快速选择" }, fontSize = 13.sp)
                        }
                        DropdownMenu(expanded = selectOpen, onDismissRequest = { selectOpen = false }) {
                            options.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.name, fontSize = 13.sp) },
                                    onClick = {
                                        selectedName = option.name
                                        text = option.value
                                        selectOpen = false
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (button != 1) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(tip) },
                        singleLine = msgType != "long_text",
                        maxLines = if (msgType == "long_text") 5 else 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { MobileActionHandler.cancel(state.id) }) { Text("取消") }
                if (button == 3) {
                    TextButton(onClick = { MobileActionHandler.copy(text) }) { Text("复制") }
                }
                if (button == 4) {
                    TextButton(onClick = { text = "" }) { Text("清空") }
                }
            }
        },
        confirmButton = {
            if (button != 1) {
                TextButton(onClick = { MobileActionHandler.confirmInput(state.id, inputId, text) }) {
                    Text("确定")
                }
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MultiInputDialog(state: ActionDialogState) {
    val config = state.config
    val title = config.str("title").ifEmpty { "输入" }
    val message = config.str("msg")
    val inputs = config.getAsJsonArray("input")
    val captcha = config.getAsJsonObject("captcha")
    val angleField = captcha?.str("angleField")?.ifEmpty { null } ?: "angle"
    val outerImage = captcha?.let {
        it.str("outerImage").ifEmpty {
            it.str("masterImage").ifEmpty { it.str("outer_image").ifEmpty { it.str("master_image") } }
        }
    }.orEmpty()
    val innerImage = captcha?.let {
        it.str("innerImage").ifEmpty {
            it.str("thumbImage").ifEmpty { it.str("inner_image").ifEmpty { it.str("thumb_image") } }
        }
    }.orEmpty()
    val showCaptcha = captcha?.str("type") == "rotate" &&
        captcha.str("mode") == "innerRotateAlignOuter" &&
        outerImage.isNotEmpty() && innerImage.isNotEmpty()
    val values = remember(state.id) {
        mutableStateMapOf<String, String>().apply {
            inputs?.forEach { element ->
                val obj = element.asJsonObject
                put(obj.str("id"), obj.str("value"))
            }
            if (showCaptcha && !containsKey(angleField)) put(angleField, "0")
        }
    }
    var angle by remember(state.id) { mutableFloatStateOf(values[angleField]?.toFloatOrNull() ?: 0f) }
    val innerScale = remember(state.id) {
        val raw = runCatching {
            captcha?.get("innerScale")?.asDouble
                ?: captcha?.get("thumbScale")?.asDouble
                ?: captcha?.get("innerRatio")?.asDouble
                ?: 0.68
        }.getOrDefault(0.68)
        val value = if (raw > 1) raw / 100.0 else raw
        value.coerceIn(0.2, 1.0).toFloat()
    }
    var componentSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember { mutableStateOf<Float?>(null) }
    var dragFrom by remember { mutableFloatStateOf(0f) }

    AlertDialog(
        onDismissRequest = { MobileActionHandler.cancel(state.id) },
        title = { Text(title) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (message.isNotEmpty()) {
                    Text(
                        message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                if (showCaptcha) {
                    Box(
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(240.dp)
                            .onSizeChanged { componentSize = it }
                            .pointerInput(state.id, componentSize) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        dragStart = pointerAngle(offset, componentSize)
                                        dragFrom = angle
                                    },
                                    onDrag = { change, _ ->
                                        val start = dragStart ?: return@detectDragGestures
                                        val current = pointerAngle(change.position, componentSize)
                                        angle = normalizeAngle(dragFrom + (current - start))
                                        values[angleField] = angle.toInt().toString()
                                    },
                                    onDragEnd = { dragStart = null },
                                    onDragCancel = { dragStart = null },
                                )
                            },
                    ) {
                        AsyncImage(
                            model = actionImageModel(outerImage),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(240.dp)
                                .clip(CircleShape),
                        )
                        AsyncImage(
                            model = actionImageModel(innerImage),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size((240 * innerScale).dp)
                                .clip(CircleShape)
                                .graphicsLayer(rotationZ = angle),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("旋转 ${angle.toInt()}°", fontSize = 12.sp)
                        androidx.compose.material3.Slider(
                            value = angle,
                            onValueChange = {
                                angle = normalizeAngle(it)
                                values[angleField] = angle.toInt().toString()
                            },
                            valueRange = 0f..359f,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 8.dp),
                        )
                    }
                }
                inputs?.forEach { element ->
                    val input = element.asJsonObject
                    val key = input.str("id")
                    if (input.bool("hidden")) return@forEach
                    if (showCaptcha && key == angleField) return@forEach
                    val name = input.str("name")
                    OutlinedTextField(
                        value = values[key].orEmpty(),
                        onValueChange = { values[key] = it },
                        label = { Text(name, fontSize = 13.sp) },
                        placeholder = { Text(input.str("tip"), fontSize = 13.sp) },
                        readOnly = input.bool("readOnly"),
                        visualTransformation = if (input.bool("obscureText") || name.contains("密码")) {
                            androidx.compose.ui.text.input.PasswordVisualTransformation()
                        } else androidx.compose.ui.text.input.VisualTransformation.None,
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { MobileActionHandler.cancel(state.id) }) {
                Text(captcha?.str("cancelText").orEmpty().ifEmpty { "取消" })
            }
        },
        confirmButton = {
            TextButton(onClick = { MobileActionHandler.confirmMultiInput(state.id, values.toMap()) }) {
                Text(captcha?.str("confirmText").orEmpty().ifEmpty { "确定" })
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MenuDialog(state: ActionDialogState) {
    val config = state.config
    val options = parseMenuOptions(config.getAsJsonArray("option"))
    var selected by remember(state.id) { mutableIntStateOf(config.int("selectedIndex", -1)) }
    AlertDialog(
        onDismissRequest = { MobileActionHandler.cancel(state.id) },
        title = { Text(config.str("title").ifEmpty { "选择" }) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                val message = config.str("msg")
                if (message.isNotEmpty()) {
                    Text(
                        message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { index, option ->
                        FilterChip(
                            selected = selected == index,
                            onClick = { selected = if (selected == index) -1 else index },
                            label = { Text(option.name, fontSize = 13.sp) },
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { MobileActionHandler.cancel(state.id) }) { Text("取消") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (selected in options.indices) MobileActionHandler.confirmMenu(state.id, selected)
                    else MobileActionHandler.showToast("请选择一项")
                },
            ) { Text("确定") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectDialog(state: ActionDialogState) {
    val config = state.config
    val options = parseMenuOptions(config.getAsJsonArray("option"))
    val selected = remember(state.id) {
        mutableStateListOf<Int>().apply {
            options.forEachIndexed { index, option -> if (option.selected) add(index) }
        }
    }
    AlertDialog(
        onDismissRequest = { MobileActionHandler.cancel(state.id) },
        title = { Text(config.str("title").ifEmpty { "多选" }) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                val message = config.str("msg")
                if (message.isNotEmpty()) {
                    Text(
                        message,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { index, option ->
                        FilterChip(
                            selected = index in selected,
                            onClick = {
                                if (index in selected) selected.remove(index) else selected.add(index)
                            },
                            label = { Text(option.name, fontSize = 13.sp) },
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { MobileActionHandler.cancel(state.id) }) { Text("取消") }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val actions = selected.mapNotNull { options.getOrNull(it)?.action }.filter { it.isNotEmpty() }
                    MobileActionHandler.confirmSelect(state.id, actions)
                },
            ) { Text("确定") }
        },
    )
}

@Composable
private fun MsgBoxDialog(state: ActionDialogState) {
    val config = state.config
    val imageUrl = config.str("imageUrl")
    val message = config.str("htmlMsg").replace(Regex("<[^>]*>"), "").ifEmpty { config.str("msg") }
    AlertDialog(
        onDismissRequest = { MobileActionHandler.cancel(state.id) },
        title = { Text(config.str("title").ifEmpty { "消息" }) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState())) {
                if (imageUrl.isNotEmpty()) {
                    AsyncImage(
                        model = actionImageModel(imageUrl),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(config.double("imageHeight", 200.0).toInt().coerceIn(120, 300).dp)
                            .padding(bottom = 12.dp),
                    )
                }
                if (message.isNotEmpty()) Text(message, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { MobileActionHandler.confirmMsgBox(state.id) }) { Text("确定") }
        },
    )
}

@Composable
private fun QrCodeView(data: String, size: Int, modifier: Modifier = Modifier) {
    val bitmap = remember(data, size) { runCatching { buildQrBitmap(data, size * 2) }.getOrNull() }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = modifier
                .size(size.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .padding(8.dp),
        )
    } else {
        Text("二维码生成失败", fontSize = 12.sp, modifier = modifier)
    }
}

private fun buildQrBitmap(data: String, size: Int): Bitmap {
    val matrix = QRCodeWriter().encode(data, BarcodeFormat.QR_CODE, size, size)
    val pixels = IntArray(size * size)
    for (y in 0 until size) {
        for (x in 0 until size) {
            pixels[y * size + x] = if (matrix[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
    }
    return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
}

private data class DialogOption(val name: String, val action: String, val selected: Boolean)

private fun parseMenuOptions(array: JsonArray?): List<DialogOption> {
    if (array == null) return emptyList()
    return array.mapNotNull { element ->
        when {
            element.isJsonObject -> {
                val obj = element.asJsonObject
                DialogOption(
                    name = obj.str("name"),
                    action = obj.str("action"),
                    selected = runCatching { obj.get("selected")?.asBoolean ?: false }.getOrDefault(false),
                )
            }
            element.isJsonPrimitive -> {
                val text = element.asString
                val index = text.indexOf('$')
                if (index >= 0) DialogOption(text.substring(0, index), text.substring(index + 1), false)
                else DialogOption(text, text, false)
            }
            else -> null
        }
    }
}

private data class SelectOption(val name: String, val value: String)

private fun parseSelectData(raw: String): List<SelectOption> {
    if (raw.isBlank()) return emptyList()
    return raw.split(",").mapNotNull { item ->
        val parts = item.split(":=")
        when {
            parts.size == 2 -> SelectOption(parts[0].trim(), parts[1].trim())
            parts.size == 1 && parts[0].isNotBlank() -> SelectOption(parts[0].trim(), parts[0].trim())
            else -> null
        }
    }
}

private fun actionImageModel(raw: String): Any {
    val text = raw.trim()
    if (text.startsWith("data:image") && text.contains(",")) {
        val payload = text.substringAfter(",")
        return runCatching { android.util.Base64.decode(payload, android.util.Base64.DEFAULT) }.getOrElse { text }
    }
    return text
}

private fun pointerAngle(position: Offset, size: IntSize): Float {
    if (size.width <= 0 || size.height <= 0) return 0f
    val dx = position.x - size.width / 2f
    val dy = position.y - size.height / 2f
    return (atan2(dy, dx) * 180.0 / PI).toFloat()
}

private fun normalizeAngle(value: Float): Float {
    val normalized = value % 360f
    return if (normalized < 0) normalized + 360f else normalized
}

private fun JsonObject.str(key: String): String =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean ?: default }.getOrDefault(default)

private fun JsonObject.int(key: String, default: Int): Int =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt ?: default }.getOrDefault(default)

private fun JsonObject.double(key: String, default: Double): Double =
    runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asDouble ?: default }.getOrDefault(default)
