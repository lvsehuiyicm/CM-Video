package com.github.tvbox.osc.mobile.ui.home

import androidx.compose.runtime.Composable
import com.github.tvbox.osc.mobile.ui.home.diy.DiyRoot

/** 设置 → 首页DIY：主题库、生效规则、源码编辑与预览 */
@Composable
fun RfwThemeScreen(onBack: () -> Unit) = DiyRoot(onBack)
