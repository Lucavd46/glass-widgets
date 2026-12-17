package com.glass.widgets.app

import android.content.Context
import com.glass.widgets.core.contracts.FeatureRegistry
import com.glass.widgets.core.model.WidgetType
import com.glass.widgets.feature.activity.DynamicActivityFeature
import com.glass.widgets.feature.battery.BatteryHubFeature
import com.glass.widgets.feature.builder.BuilderFeature
import com.glass.widgets.feature.campus.CampusFeature
import com.glass.widgets.feature.clock.SmartClockFeature
import com.glass.widgets.feature.concert.ConcertFeature
import com.glass.widgets.feature.dayprogress.DayProgressFeature
import com.glass.widgets.feature.dripr.DriprFeature
import com.glass.widgets.feature.drops.DropFeature
import com.glass.widgets.feature.focus.FocusFeature
import com.glass.widgets.feature.jarvis.JarvisFeature
import com.glass.widgets.feature.memories.MemoriesFeature
import com.glass.widgets.feature.music.MusicGlassFeature
import com.glass.widgets.feature.night.NightFeature
import com.glass.widgets.feature.parcel.ParcelFeature
import com.glass.widgets.feature.quickcontrol.QuickControlFeature
import com.glass.widgets.feature.sneakers.SneakerFeature
import com.glass.widgets.feature.social.SocialHubFeature
import com.glass.widgets.feature.transport.TransportFeature

/**
 * Branche les implémentations des fonctionnalités sur les contrats de [FeatureRegistry]
 * (sources de données partagées et écrans de gestion).
 */
object FeatureWiring {
    fun wire(context: Context) {
        val app = context.applicationContext
        // Sources partagées entre widgets
        FeatureRegistry.outfits = DriprFeature.outfits(app)
        FeatureRegistry.sneakers = SneakerFeature.source(app)
        FeatureRegistry.drops = DropFeature.events(app)
        FeatureRegistry.concerts = ConcertFeature.events(app)
        FeatureRegistry.tasks = FocusFeature.tasks(app)
        FeatureRegistry.courses = CampusFeature.courses(app)
        FeatureRegistry.transport = TransportFeature.source(app)
        FeatureRegistry.contacts = QuickControlFeature.contacts(app)

        // Écrans de gestion
        val s = FeatureRegistry.screens
        s[WidgetType.SMART_CLOCK] = SmartClockFeature.screen
        s[WidgetType.MUSIC_GLASS] = MusicGlassFeature.screen
        s[WidgetType.MEMORIES] = MemoriesFeature.screen
        s[WidgetType.BATTERY_HUB] = BatteryHubFeature.screen
        s[WidgetType.DRIPR_DAILY] = DriprFeature.screen
        s[WidgetType.CONCERT_RADAR] = ConcertFeature.screen
        s[WidgetType.PARCEL_TRACKER] = ParcelFeature.screen
        s[WidgetType.JARVIS] = JarvisFeature.screen
        s[WidgetType.SMART_CAMPUS] = CampusFeature.screen
        s[WidgetType.QUICK_CONTROL] = QuickControlFeature.screen
        s[WidgetType.DYNAMIC_ACTIVITY] = DynamicActivityFeature.screen
        s[WidgetType.SNEAKER_ROTATION] = SneakerFeature.screen
        s[WidgetType.SOCIAL_HUB] = SocialHubFeature.screen
        s[WidgetType.NIGHT_MODE] = NightFeature.screen
        s[WidgetType.SMART_TRANSPORT] = TransportFeature.screen
        s[WidgetType.FOCUS] = FocusFeature.screen
        s[WidgetType.DROP_RADAR] = DropFeature.screen
        s[WidgetType.DAY_PROGRESS] = DayProgressFeature.screen
        s[WidgetType.CUSTOM] = BuilderFeature.screen

        JarvisFeature.init(app)
    }
}
