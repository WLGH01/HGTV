package com.wlgh.hgtv

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.compose.runtime.*
import com.wlgh.hgtv.data.Api
import com.wlgh.hgtv.data.Site
import com.wlgh.hgtv.data.Store
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.wlgh.hgtv.data.CoverLoader
import com.wlgh.hgtv.ui.HgTheme

val LocalApi = staticCompositionLocalOf<Api> { error("未选择数据源") }
val LocalSwitchSite = staticCompositionLocalOf<(Site) -> Unit> { error("未初始化设置") }

/**
 * 原生入口。手机与 TV 的界面分别在 flavor source set 的 AppRoot() 中实现：
 *  - src/phone -> 手机端 Material3 界面
 *  - src/tv    -> 电视端大屏/遥控器界面
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        CoverLoader.init(applicationContext)
        Updates.observeInstallation(this)
        setContent {
            var selected by remember { mutableStateOf(Store.site(applicationContext)) }
            // 每个站点有独立的导航、缓存和协程生命周期，切换后从新首页开始。
            key(selected) {
                val api = remember { Api(selected) }
                CompositionLocalProvider(LocalApi provides api, LocalSwitchSite provides { site ->
                    Store.setSite(applicationContext, site)
                    selected = site
                }) {
                    HgTheme {
                        AppRoot()
                        UpdateDialog(this@MainActivity)
                    }
                }
            }
        }
    }
}
