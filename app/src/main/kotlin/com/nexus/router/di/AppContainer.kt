package com.nexus.router.di

import android.content.Context
import androidx.room.Room
import com.nexus.router.core.data.db.NexusDatabase
import com.nexus.router.core.data.network.LocalNetworkInspector
import com.nexus.router.core.data.prefs.NexusPreferences
import com.nexus.router.core.data.repo.NexusRepository
import com.nexus.router.core.data.security.KeystoreVault
import com.nexus.router.core.router.client.RouterClient
import com.nexus.router.core.router.client.ZteF670LClient
import com.nexus.router.worker.NexusNotificationManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: NexusDatabase = Room.databaseBuilder(
        appContext,
        NexusDatabase::class.java,
        "nexus_router.db"
    ).fallbackToDestructiveMigration().build()

    val vault: KeystoreVault = KeystoreVault(appContext)
    val preferences: NexusPreferences = NexusPreferences(appContext)
    val networkInspector: LocalNetworkInspector = LocalNetworkInspector(appContext)
    val notifications: NexusNotificationManager = NexusNotificationManager(appContext)

    val routerClient: RouterClient = ZteF670LClient(
        initialConfig = preferences.settings.value.toConnectionConfig()
    )

    val repository: NexusRepository = NexusRepository(
        routerClient = routerClient,
        deviceDao = database.deviceDao(),
        auditDao = database.auditDao(),
        vault = vault,
        preferences = preferences,
        networkInspector = networkInspector
    )
}
