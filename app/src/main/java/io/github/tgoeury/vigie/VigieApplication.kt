package io.github.tgoeury.vigie

import android.app.Application
import io.github.tgoeury.vigie.data.DataStoreLocalStore
import io.github.tgoeury.vigie.data.LocalStore
import io.github.tgoeury.vigie.data.NetworkRepository
import io.github.tgoeury.vigie.data.VigieRepository
import io.github.tgoeury.vigie.work.SyncWorker

/** Dépendances de l'application, construites une fois. Quatre écrans : un conteneur manuel suffit. */
class AppContainer(application: Application) {
    val store: LocalStore = DataStoreLocalStore(application)
    val repository: VigieRepository = NetworkRepository(store)
}

class VigieApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        SyncWorker.createChannel(this)
        SyncWorker.schedule(this)
    }
}
