package com.github.tvbox.osc.mobile.ui.home.diy

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwLint
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwTheme
import com.github.tvbox.osc.mobile.ui.home.rfw.RfwThemeStore

/** 导入、导出、分享这些和系统打交道的动作 */
object DiyActions {

    /** 新建主题的起步模板：最小可用的 PeekStickyGrid 首页，带分类、轮播、海报卡片 */
    val TEMPLATE = """
// 我的主题：从这里开始改。保存前会自动检查语法。
import core.widgets;
import peek.home;

widget Chip = GestureDetector(
  onTap: event "selectType" { typeId: args.item.typeId },
  child: Container(
    margin: [ 0.0, 10.0, 8.0, 10.0 ],
    padding: [ 14.0, 0.0 ],
    alignment: { x: 0.0, y: 0.0 },
    decoration: {
      type: "box",
      color: switch args.item.selected { true: 0xFF3B82F6, false: 0xFF1E2430 },
      borderRadius: [ { x: 16.0 } ],
    },
    child: Text(
      text: args.item.typeName,
      style: { color: 0xFFFFFFFF, fontSize: 13.0, fontWeight: switch args.item.selected { true: "w700", false: "w400" } },
    ),
  ),
);

widget Poster = GestureDetector(
  onTap: event "openItem" { index: args.item.index },
  onLongPress: event "longPressItem" { index: args.item.index },
  child: Column(
    crossAxisAlignment: "start",
    children: [
      Expanded(child: ClipRRect(borderRadius: [ { x: 10.0 } ], child: T4Image(url: args.item.pic))),
      Padding(
        padding: [ 2.0, 6.0, 2.0, 0.0 ],
        child: Text(text: args.item.name, maxLines: 1, overflow: "ellipsis", style: { color: 0xFFEDEFF3, fontSize: 13.0, fontWeight: "w600" }),
      ),
    ],
  ),
);

widget Slide = GestureDetector(
  onTap: event "openRecommend" { index: args.item.index },
  child: ClipRRect(borderRadius: [ { x: 18.0 } ], child: T4Image(url: args.item.pic)),
);

widget root = Container(
  color: 0xFF0F131A,
  child: PeekStickyGrid(
    heroHeight: switch data.home.hasRecommend { true: data.home.heroHeight, false: 0.0 },
    pinnedHeight: 54.0,
    sectionHeight: 0.0,
    crossAxisCount: data.home.gridColumns,
    childAspectRatio: 0.56,
    hero: PeekCarousel(
      autoPlay: true,
      interval: 4500,
      viewportFraction: 0.92,
      activeColor: 0xFFFFFFFF,
      inactiveColor: 0x66FFFFFF,
      children: [ ...for item in data.home.home.recommend: Slide(item: item) ],
    ),
    pinnedHeader: Container(
      color: 0xFF0F131A,
      padding: [ 12.0, 0.0 ],
      child: ListView(scrollDirection: "horizontal", children: [ ...for item in data.home.classes: Chip(item: item) ]),
    ),
    sectionHeader: SizedBoxShrink(),
    empty: Center(child: Text(text: "暂无内容", style: { color: 0xFF8A93A3 })),
    children: [ ...for item in data.home.items: Poster(item: item) ],
  ),
);
""".trimStart()

    fun fileName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun readUri(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
    }.getOrNull()

    fun writeUri(context: Context, uri: Uri, text: String): Boolean = runCatching {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
    }.getOrDefault(false)

    fun clipboardText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
    }

    fun share(context: Context, theme: RfwTheme) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${theme.name}.rfwtxt")
            putExtra(Intent.EXTRA_TEXT, theme.source)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "分享主题源码").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** 导入一段源码：先过语法检查，解析不了的直接拒绝，其余问题导入后在详情页里看 */
    fun import(context: Context, rawName: String?, source: String?): RfwTheme? {
        if (source.isNullOrBlank()) {
            toast(context, "没有读到内容")
            return null
        }
        val report = RfwLint.check(source, scenarios = false)
        if (!report.parsed) {
            val first = report.errors.firstOrNull()
            toast(context, "无法导入：第 ${first?.line} 行 ${first?.message}")
            return null
        }
        val name = rawName
            ?.substringBeforeLast('.')
            ?.takeIf { it.isNotBlank() }
            ?: source.lineSequence().firstOrNull { it.trimStart().startsWith("//") }
                ?.trimStart()?.removePrefix("//")?.substringBefore("：")?.trim()?.take(24)
            ?: "导入的主题"
        val theme = RfwThemeStore.createUserTheme(context, name, source)
        toast(context, if (report.ok) "已导入「${theme.name}」" else "已导入「${theme.name}」，有 ${report.errors.size} 个问题待修复")
        return theme
    }

    fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
}
