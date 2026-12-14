package com.miasoft.fishingspots // <-- ДОЛЖНО БЫТЬ ИМЕННО ТАК

import android.app.Application
import com.yandex.mapkit.MapKitFactory

class FishingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // ВСТАВЬТЕ СЮДА ВАШ НАСТОЯЩИЙ API КЛЮЧ ЯНДЕКСА
        MapKitFactory.setApiKey("f71cbc62-ac60-4d3d-b856-9a0b6d57f2af")
        MapKitFactory.initialize(this)
    }
}