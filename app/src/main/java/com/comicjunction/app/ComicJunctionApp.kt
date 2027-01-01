package com.comicjunction.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache
import com.comicjunction.app.adblock.AdBlocker
import com.comicjunction.app.adblock.UserAdBlockRuleStore
import com.comicjunction.app.backup.BackupManager
import com.comicjunction.app.catalog.CatalogRepository
import com.comicjunction.app.data.AppDatabase
import com.comicjunction.app.data.AppSettings
import com.comicjunction.app.data.CListStore
import com.comicjunction.app.data.ManhwaRepository
import com.comicjunction.app.data.NavLearningStore
import com.comicjunction.app.data.ScrollPositionStore
import com.comicjunction.app.download.ChapterDownloadManager
import com.comicjunction.app.download.ExportHistoryStore
import com.comicjunction.app.download.OfflineChapterStore
import com.comicjunction.app.network.DohDnsResolver
import com.comicjunction.app.storage.PrivateCoverStorage
import com.comicjunction.app.updates.ChapterUpdateStore
import com.comicjunction.app.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class ComicJunctionApp : Application(), ImageLoaderFactory {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var coverStorage: PrivateCoverStorage
        private set

    lateinit var database: AppDatabase
        private set

    lateinit var repository: ManhwaRepository
        private set

    lateinit var vaultRepository: VaultRepository
        private set

    lateinit var catalogRepository: CatalogRepository
        private set

    lateinit var navLearningStore: NavLearningStore
        private set

    lateinit var adBlocker: AdBlocker
        private set

    lateinit var userAdBlockRules: UserAdBlockRuleStore
        private set

    lateinit var offlineStore: OfflineChapterStore
        private set

    lateinit var exportHistoryStore: ExportHistoryStore
        private set

    lateinit var chapterUpdateStore: ChapterUpdateStore
        private set

    lateinit var scrollPositionStore: ScrollPositionStore
        private set

    lateinit var cListStore: CListStore
        private set

    lateinit var downloadManager: ChapterDownloadManager
        private set

    lateinit var settings: AppSettings
        private set

    lateinit var backupManager: BackupManager
        private set

    override fun onCreate() {
        super.onCreate()
        settings = AppSettings(this)
        navLearningStore = NavLearningStore(this)
        coverStorage = PrivateCoverStorage(this)
        database = AppDatabase.getInstance(this)
        repository = ManhwaRepository(database.manhwaDao(), coverStorage)
        vaultRepository = VaultRepository(this)
        catalogRepository = CatalogRepository(this)
        adBlocker = AdBlocker(this)
        userAdBlockRules = UserAdBlockRuleStore(this)
        offlineStore = OfflineChapterStore(this)
        exportHistoryStore = ExportHistoryStore(this)
        chapterUpdateStore = ChapterUpdateStore(this)
        scrollPositionStore = ScrollPositionStore(this)
        cListStore = CListStore(this)
        downloadManager = ChapterDownloadManager(this, offlineStore, adBlocker)
        backupManager = BackupManager(this, repository, settings, navLearningStore, vaultRepository, userAdBlockRules)

        appScope.launch { coverStorage.ensureDirectoryReadyAsync() }
        appScope.launch { adBlocker.preloadAsync() }
        appScope.launch { offlineStore.refreshPublicCounts() }
        appScope.launch { exportHistoryStore.loadAsync() }
        appScope.launch { chapterUpdateStore.loadAsync() }
        appScope.launch { scrollPositionStore.loadAsync() }
        appScope.launch { cListStore.loadAsync() }
        appScope.launch { runCatching { database.openHelper.readableDatabase } }
        appScope.launch { runCatching { com.comicjunction.app.appupdate.AppUpdateDownloader.cleanOldApks(this@ComicJunctionApp) } }
    }

    override fun newImageLoader(): ImageLoader {
        val okHttp = sharedHttpClient.newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(okHttp)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.22)
                    .build()
            }
            .diskCache(null)
            .crossfade(160)
            .allowHardware(true)
            .respectCacheHeaders(false)
            .build()
    }

    companion object {
        val sharedHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .dns(DohDnsResolver)
                .retryOnConnectionFailure(true)
                .build()
        }
    }
}
