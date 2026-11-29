package com.flue.launcher.service

import android.service.notification.NotificationListenerService

/**
 * 极简通知监听服务。
 *
 * 表盘上的媒体控制（`media_play_pause` / `media_next` …）需要
 * `MediaSessionManager.getActiveSessions(component)`，而该接口要求传入一个**已授权**的
 * 通知监听组件。Flue 里这个组件承载了整个通知中心，本移植版本只需要它的「身份」，
 * 因此保持最小实现：授权后即可查询活跃媒体会话，未授权时渲染层会退回媒体按键。
 */
class WLauncherNotificationListener : NotificationListenerService()
