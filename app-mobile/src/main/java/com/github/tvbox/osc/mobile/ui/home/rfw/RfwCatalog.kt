package com.github.tvbox.osc.mobile.ui.home.rfw

/**
 * 宿主提供的组件名清单。core 是 RFW 自带的通用组件，peek 是 PeekPro 给首页主题开放的壳子组件。
 * 求值器靠它区分「宿主组件」和「主题内定义的组件」。
 */
object RfwCatalog {

    val CORE: Set<String> = setOf(
        "AnimationDefaults", "Align", "AspectRatio", "Center", "ClipRRect", "ColoredBox",
        "Column", "Container", "DefaultTextStyle", "Directionality", "Expanded", "Flexible",
        "FittedBox", "FractionallySizedBox", "GestureDetector", "GridView", "Icon", "IconTheme",
        "IntrinsicHeight", "IntrinsicWidth", "Image", "ListBody", "ListView", "Opacity", "Padding",
        "Placeholder", "Positioned", "Rotation", "Row", "SafeArea", "Scale", "SingleChildScrollView",
        "SizedBox", "SizedBoxExpand", "SizedBoxShrink", "Spacer", "Stack", "Text", "Wrap",
    )

    val PEEK: Set<String> = setOf(
        "T4Image", "PeekMdbRatings", "PeekTrailerSlide", "PeekCarousel", "PeekGlass", "PeekImmersiveScaffold", "PeekImmersiveHero",
        "PeekImmersiveBackdrop", "PeekStickyGrid", "PeekThemeInspector", "PeekDrawer", "PeekMorph", "PeekCarouselScene",
    )

    val ALL: Set<String> = CORE + PEEK
}
