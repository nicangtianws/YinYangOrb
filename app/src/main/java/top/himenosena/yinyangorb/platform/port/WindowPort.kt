package top.himenosena.yinyangorb.platform.port

import top.himenosena.yinyangorb.core.orb.ReboundParams

/** 窗口端口事件回调。 */
data class WindowEventListeners(
    val onOutsideTouch: () -> Unit = {},
    val onForegroundChanged: (String?) -> Unit = {}
)

/** 窗口端口：四层覆盖窗口的建/拆/更新与事件上报。 */
interface WindowPort {
    fun setEventListeners(listeners: WindowEventListeners)

    fun setResultActionHandler(handler: ((ResultAction) -> Unit)?)

    fun showBall(layout: BallLayout, visual: OrbVisualState)

    fun updateBallLayout(layout: BallLayout)

    fun updateBallVisual(visual: OrbVisualState)

    fun reboundBall(target: BallLayout, params: ReboundParams)

    fun hideBall()

    /** 临时允许/禁止球窗口接收触摸（点击穿透注入期间避免球窗口拦截注入的点击）。 */
    fun setBallTouchable(touchable: Boolean)

    /** 设置阴阳玉整体透明度（0.3~1.0）。 */
    fun setBallAlpha(alpha: Float)

    fun showAim(state: AimLayerState)

    fun hideAim()

    fun updateSelection(state: SelectionLayerState)

    fun hideSelection()

    fun showResult(state: ResultPanelViewState)

    fun hideResult()

    fun hideAllTransient()

    fun showToast(key: ToastKey)

    fun hapticFeedback()
}
