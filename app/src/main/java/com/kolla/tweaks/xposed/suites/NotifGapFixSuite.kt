package com.kolla.tweaks.xposed.suites

import android.util.Log
import android.view.View
import android.view.ViewGroup
import com.kolla.tweaks.feature.FeatureIds
import com.kolla.tweaks.xposed.ConfigView
import com.kolla.tweaks.xposed.FeatureInstaller
import com.kolla.tweaks.xposed.FeatureSuite
import com.kolla.tweaks.xposed.TargetInfo
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Fixes the excessive empty vertical gap below the 4x2 Mix Widget / Media container inside the
 * OriginOS Notification Shade (OriginOS 5, 6 & 7).
 *
 * Ported from OriginHooks `NotificationGapFixHook` (MIT, project-owned; see NOTICE.md).
 * Changes from upstream:
 *  - installed/uninstalled dynamically by the Kolla FeatureHost instead of unconditional install;
 *  - hooks are registered through FeatureInstaller with stable ids;
 *  - the enabled gate is re-read from live remote preferences on every call, so switching the
 *    tweak off takes effect immediately even before the suite is uninstalled.
 */
class NotifGapFixSuite : FeatureSuite {
    override val id: String = FeatureIds.NOTIF_GAP_FIX

    override fun appliesTo(target: TargetInfo): Boolean =
        !target.isSystemServer && target.packageName == PKG_SYSTEMUI

    override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
        val classLoader = target.classLoader ?: error("no SystemUI classloader")
        val algoCls = runCatching {
            Class.forName(
                "com.vivo.systemui.statusbar.notification.stack.VivoStackScrollAlgorithm",
                false,
                classLoader,
            )
        }.getOrNull() ?: Class.forName(
            "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm",
            false,
            classLoader,
        )
        val ambientCls = Class.forName(
            "com.android.systemui.statusbar.notification.stack.AmbientState",
            false,
            classLoader,
        )
        val mReset = findMethod(algoCls, "resetViewStates", ambientCls, Int::class.javaPrimitiveType!!)
            ?: error("resetViewStates not found on ${algoCls.name}")
        val fHostView = findField(algoCls, "mHostView")
            ?: error("mHostView not found on ${algoCls.name}")
        val expViewCls = Class.forName(
            "com.android.systemui.statusbar.notification.row.ExpandableView",
            false,
            classLoader,
        )
        val mGetViewState = expViewCls.getMethod("getViewState")
        val stateCls = mGetViewState.returnType
        val fHeight = findField(stateCls, "height")
        val fYTrans = findField(stateCls, "mYTranslation")

        val loggedFix = BooleanArray(1)
        installer.hook(mReset, "resetViewStates") { chain ->
            val res = chain.proceed()
            if (config.enabled(id)) {
                runCatching {
                    val host = fHostView.get(chain.thisObject) as? ViewGroup ?: return@runCatching
                    fixGap(installer, host, mGetViewState, fHeight, fYTrans, loggedFix)
                }
            }
            res
        }
        installer.onUninstall {
            installer.api.log(Log.INFO, LOG_TAG, "NotifGapFix uninstalled")
        }
        installer.api.log(Log.INFO, LOG_TAG, "Hooked ${algoCls.simpleName}.resetViewStates (${target.processName})")
    }

    private fun fixGap(
        installer: FeatureInstaller,
        host: ViewGroup,
        mGetViewState: Method,
        fHeight: Field?,
        fYTrans: Field?,
        loggedFix: BooleanArray,
    ) {
        if (fHeight == null) return
        var targetIndex = -1
        var targetChild: View? = null
        for (i in 0 until host.childCount) {
            val child = host.getChildAt(i)
            if (child.javaClass.name == MEDIA_CONTAINER_CLASS && hasMixCard(child)) {
                targetIndex = i
                targetChild = child
                break
            }
        }
        val child = targetChild ?: return
        val actualH = child.height.takeIf { it > 0 } ?: child.measuredHeight
        if (actualH <= 0) return

        val state = runCatching { mGetViewState.invoke(child) }.getOrNull() ?: return
        val stateH = fHeight.getInt(state)
        if (stateH <= actualH) return

        val deltaY = (actualH - stateH).toFloat()
        fHeight.setInt(state, actualH)
        if (fYTrans != null) {
            for (i in (targetIndex + 1) until host.childCount) {
                val nextChild = host.getChildAt(i) ?: continue
                val nextState = runCatching { mGetViewState.invoke(nextChild) }.getOrNull() ?: continue
                fYTrans.setFloat(nextState, fYTrans.getFloat(nextState) + deltaY)
            }
        }
        if (!loggedFix[0]) {
            loggedFix[0] = true
            installer.api.log(
                Log.INFO,
                LOG_TAG,
                "Adjusted mix card ViewState height $stateH -> $actualH (shift=$deltaY)",
            )
        }
    }

    private fun hasMixCard(view: View): Boolean {
        if (view.javaClass.name == MIX_CARD_CLASS) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (hasMixCard(view.getChildAt(i))) return true
            }
        }
        return false
    }

    private fun findField(cls: Class<*>?, name: String): Field? {
        var cur = cls
        while (cur != null) {
            runCatching {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findMethod(cls: Class<*>?, name: String, vararg params: Class<*>): Method? {
        var cur = cls
        while (cur != null) {
            runCatching {
                return cur.getDeclaredMethod(name, *params).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val LOG_TAG = "VectorContext"
        private const val PKG_SYSTEMUI = "com.android.systemui"
        private const val MEDIA_CONTAINER_CLASS =
            "com.android.systemui.statusbar.notification.stack.MediaContainerView"
        private const val MIX_CARD_CLASS =
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.Vivo4x2MixWidgetContainer"
    }
}
