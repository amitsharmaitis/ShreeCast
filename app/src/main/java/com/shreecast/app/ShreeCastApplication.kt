package com.shreecast.app

import android.app.Application
import com.shreecast.app.casting.CastManager
import com.shreecast.app.casting.DeviceDiscoveryService
import com.shreecast.app.casting.DlnaController
import com.shreecast.app.casting.LocalMediaHttpServer
import com.shreecast.app.casting.MediaStreamHandler
import com.shreecast.app.casting.MulticastLockManager
import com.shreecast.app.casting.SmartRemoteController
import com.shreecast.app.casting.VideoTranscoder
import com.shreecast.app.core.network.LocalIpProvider
import com.shreecast.app.core.network.NetworkMonitor
import com.shreecast.app.data.local.DataStoreManager
import com.shreecast.app.data.repository.DeviceRepositoryImpl
import com.shreecast.app.data.repository.MediaRepositoryImpl
import com.shreecast.app.domain.repository.DeviceRepository
import com.shreecast.app.domain.repository.MediaRepository
import com.shreecast.app.domain.usecase.CastMediaUseCase
import com.shreecast.app.domain.usecase.ConnectDeviceUseCase
import com.shreecast.app.domain.usecase.DiscoverDevicesUseCase
import com.shreecast.app.domain.usecase.StopCastingUseCase
import com.shreecast.app.system.SystemIntegrationCoordinator

class AppContainer(application: Application) {
    val localIpProvider = LocalIpProvider(application)
    val networkMonitor = NetworkMonitor(application, localIpProvider)
    val dataStoreManager = DataStoreManager(application)

    private val multicastLockManager = MulticastLockManager(application)
    val deviceDiscoveryService = DeviceDiscoveryService(application, multicastLockManager)
    val dlnaController = DlnaController(deviceDiscoveryService)

    private val mediaStreamHandler = MediaStreamHandler(application.contentResolver)
    val localMediaHttpServer = LocalMediaHttpServer(localIpProvider, mediaStreamHandler)
    val videoTranscoder = VideoTranscoder(application.applicationContext)
    val castManager = CastManager(dlnaController, localMediaHttpServer, dataStoreManager, videoTranscoder)

    val deviceRepository: DeviceRepository = DeviceRepositoryImpl(
        discoveryService = deviceDiscoveryService,
        dlnaController = dlnaController,
        dataStoreManager = dataStoreManager,
        networkMonitor = networkMonitor
    )

    val smartRemoteController = SmartRemoteController(deviceRepository, castManager)

    val systemIntegrationCoordinator = SystemIntegrationCoordinator(
        context = application.applicationContext,
        deviceRepository = deviceRepository,
        castManager = castManager,
        smartRemoteController = smartRemoteController,
        dataStoreManager = dataStoreManager
    )

    val mediaRepository: MediaRepository = MediaRepositoryImpl(application.contentResolver)

    val discoverDevicesUseCase = DiscoverDevicesUseCase(deviceRepository)
    val connectDeviceUseCase = ConnectDeviceUseCase(deviceRepository)
    val castMediaUseCase = CastMediaUseCase(castManager, mediaRepository)
    val stopCastingUseCase = StopCastingUseCase(castManager)
}

class ShreeCastApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.networkMonitor.startMonitoring()
        container.systemIntegrationCoordinator.start()
    }

    override fun onTerminate() {
        container.localMediaHttpServer.stop()
        container.deviceDiscoveryService.unbind()
        container.networkMonitor.stopMonitoring()
        super.onTerminate()
    }
}
