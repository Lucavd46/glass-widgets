package com.glass.widgets.app

import com.glass.widgets.core.glance.GlassAppWidget
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.clock.SmartClockWidget
import com.glass.widgets.feature.clock.SmartClockWidgetReceiver
import com.glass.widgets.feature.music.MusicGlassWidget
import com.glass.widgets.feature.music.MusicGlassWidgetReceiver
import com.glass.widgets.feature.memories.MemoriesWidget
import com.glass.widgets.feature.memories.MemoriesWidgetReceiver
import com.glass.widgets.feature.battery.BatteryHubWidget
import com.glass.widgets.feature.battery.BatteryHubWidgetReceiver
import com.glass.widgets.feature.dripr.DriprDailyWidget
import com.glass.widgets.feature.dripr.DriprDailyWidgetReceiver
import com.glass.widgets.feature.concert.ConcertRadarWidget
import com.glass.widgets.feature.concert.ConcertRadarWidgetReceiver
import com.glass.widgets.feature.parcel.ParcelTrackerWidget
import com.glass.widgets.feature.parcel.ParcelTrackerWidgetReceiver
import com.glass.widgets.feature.jarvis.JarvisWidget
import com.glass.widgets.feature.jarvis.JarvisWidgetReceiver
import com.glass.widgets.feature.campus.SmartCampusWidget
import com.glass.widgets.feature.campus.SmartCampusWidgetReceiver
import com.glass.widgets.feature.quickcontrol.QuickControlWidget
import com.glass.widgets.feature.quickcontrol.QuickControlWidgetReceiver
import com.glass.widgets.feature.activity.DynamicActivityWidget
import com.glass.widgets.feature.activity.DynamicActivityWidgetReceiver
import com.glass.widgets.feature.sneakers.SneakerRotationWidget
import com.glass.widgets.feature.sneakers.SneakerRotationWidgetReceiver
import com.glass.widgets.feature.social.SocialHubWidget
import com.glass.widgets.feature.social.SocialHubWidgetReceiver
import com.glass.widgets.feature.night.NightModeWidget
import com.glass.widgets.feature.night.NightModeWidgetReceiver
import com.glass.widgets.feature.transport.SmartTransportWidget
import com.glass.widgets.feature.transport.SmartTransportWidgetReceiver
import com.glass.widgets.feature.focus.FocusWidget
import com.glass.widgets.feature.focus.FocusWidgetReceiver
import com.glass.widgets.feature.drops.DropRadarWidget
import com.glass.widgets.feature.drops.DropRadarWidgetReceiver
import com.glass.widgets.feature.dayprogress.DayProgressWidget
import com.glass.widgets.feature.dayprogress.DayProgressWidgetReceiver
import com.glass.widgets.feature.builder.CustomWidget
import com.glass.widgets.feature.builder.CustomWidgetReceiver

/** Association type de widget → implémentation Glance et récepteur déclaré dans le manifeste. */
object WidgetRegistry {
    fun widget(type: WidgetType): GlassAppWidget<*> = when (type) {
        WidgetType.SMART_CLOCK -> SmartClockWidget()
        WidgetType.MUSIC_GLASS -> MusicGlassWidget()
        WidgetType.MEMORIES -> MemoriesWidget()
        WidgetType.BATTERY_HUB -> BatteryHubWidget()
        WidgetType.DRIPR_DAILY -> DriprDailyWidget()
        WidgetType.CONCERT_RADAR -> ConcertRadarWidget()
        WidgetType.PARCEL_TRACKER -> ParcelTrackerWidget()
        WidgetType.JARVIS -> JarvisWidget()
        WidgetType.SMART_CAMPUS -> SmartCampusWidget()
        WidgetType.QUICK_CONTROL -> QuickControlWidget()
        WidgetType.DYNAMIC_ACTIVITY -> DynamicActivityWidget()
        WidgetType.SNEAKER_ROTATION -> SneakerRotationWidget()
        WidgetType.SOCIAL_HUB -> SocialHubWidget()
        WidgetType.NIGHT_MODE -> NightModeWidget()
        WidgetType.SMART_TRANSPORT -> SmartTransportWidget()
        WidgetType.FOCUS -> FocusWidget()
        WidgetType.DROP_RADAR -> DropRadarWidget()
        WidgetType.DAY_PROGRESS -> DayProgressWidget()
        WidgetType.CUSTOM -> CustomWidget()
    }

    fun receiverClass(type: WidgetType): Class<*> = when (type) {
        WidgetType.SMART_CLOCK -> SmartClockWidgetReceiver::class.java
        WidgetType.MUSIC_GLASS -> MusicGlassWidgetReceiver::class.java
        WidgetType.MEMORIES -> MemoriesWidgetReceiver::class.java
        WidgetType.BATTERY_HUB -> BatteryHubWidgetReceiver::class.java
        WidgetType.DRIPR_DAILY -> DriprDailyWidgetReceiver::class.java
        WidgetType.CONCERT_RADAR -> ConcertRadarWidgetReceiver::class.java
        WidgetType.PARCEL_TRACKER -> ParcelTrackerWidgetReceiver::class.java
        WidgetType.JARVIS -> JarvisWidgetReceiver::class.java
        WidgetType.SMART_CAMPUS -> SmartCampusWidgetReceiver::class.java
        WidgetType.QUICK_CONTROL -> QuickControlWidgetReceiver::class.java
        WidgetType.DYNAMIC_ACTIVITY -> DynamicActivityWidgetReceiver::class.java
        WidgetType.SNEAKER_ROTATION -> SneakerRotationWidgetReceiver::class.java
        WidgetType.SOCIAL_HUB -> SocialHubWidgetReceiver::class.java
        WidgetType.NIGHT_MODE -> NightModeWidgetReceiver::class.java
        WidgetType.SMART_TRANSPORT -> SmartTransportWidgetReceiver::class.java
        WidgetType.FOCUS -> FocusWidgetReceiver::class.java
        WidgetType.DROP_RADAR -> DropRadarWidgetReceiver::class.java
        WidgetType.DAY_PROGRESS -> DayProgressWidgetReceiver::class.java
        WidgetType.CUSTOM -> CustomWidgetReceiver::class.java
    }
}
