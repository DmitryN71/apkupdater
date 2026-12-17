package com.apkupdater.di

import androidx.work.WorkManager
import com.apkupdater.BuildConfig
import com.apkupdater.R
import com.apkupdater.data.ui.FdroidSource
import com.apkupdater.data.ui.IzzySource
import com.apkupdater.prefs.Prefs
import com.apkupdater.repository.ApkMirrorRepository
import com.apkupdater.repository.ApkPureRepository
import com.apkupdater.repository.AppsRepository
import com.apkupdater.repository.AptoideRepository
import com.apkupdater.repository.FdroidRepository
import com.apkupdater.repository.GitHubRepository
import com.apkupdater.repository.GitLabRepository
import com.apkupdater.repository.PlayRepository
import com.apkupdater.repository.AppGalleryRepository
import com.apkupdater.repository.RuStoreRepository
import com.apkupdater.repository.SearchRepository
import com.apkupdater.repository.UpdatesRepository
import com.apkupdater.service.ApkMirrorService
import com.apkupdater.service.AppGalleryService
import com.apkupdater.service.ApkPureService
import com.apkupdater.service.AptoideService
import com.apkupdater.service.FdroidService
import com.apkupdater.service.GitHubService
import com.apkupdater.service.GitLabService
import com.apkupdater.service.RuStoreService
import com.apkupdater.util.ApkMirrorDownload
import com.apkupdater.util.ApkMirrorWebViewResolver
import com.apkupdater.util.BackgroundInstaller
import com.apkupdater.util.Badger
import com.apkupdater.util.Clipboard
import com.apkupdater.util.WatchList
import com.apkupdater.util.Downloader
import com.apkupdater.util.InstallLog
import com.apkupdater.util.AppGallerySession
import com.apkupdater.util.RuStoreSession
import com.apkupdater.util.SessionInstaller
import com.apkupdater.util.SnackBar
import com.apkupdater.util.Stringer
import com.apkupdater.util.Themer
import com.apkupdater.util.UpdatesNotification
import com.apkupdater.util.addUserAgentInterceptor
import com.apkupdater.util.countrySignals
import com.apkupdater.util.isAndroidTv
import com.apkupdater.util.play.PlayClientProvider
import com.apkupdater.viewmodel.AppsViewModel
import com.apkupdater.viewmodel.MainViewModel
import com.apkupdater.viewmodel.SearchViewModel
import com.apkupdater.viewmodel.SettingsViewModel
import com.apkupdater.viewmodel.UpdatesViewModel
import com.google.gson.GsonBuilder
import com.kryptoprefs.preferences.KryptoBuilder
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.viewmodel.dsl.viewModel
import org.koin.core.qualifier.named
import org.koin.dsl.module
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.TimeUnit


val mainModule = module {

	single { GsonBuilder().create() }

	single { Cache(File(androidContext().cacheDir, "http_cache"), 1024 * 1024 * 1024) }

	single { ConnectionPool(5, 30, TimeUnit.SECONDS) }

	single {
		HttpLoggingInterceptor().apply {
			level = HttpLoggingInterceptor.Level.BODY
		}
	}

	single {
		OkHttpClient.Builder()
			.connectionPool(get())
			.cache(get())
			.connectTimeout(15, TimeUnit.SECONDS)
			.readTimeout(20, TimeUnit.SECONDS)
			.writeTimeout(20, TimeUnit.SECONDS)
			.addUserAgentInterceptor("APKUpdater-v" + BuildConfig.VERSION_NAME)
			//.addInterceptor(get<HttpLoggingInterceptor>())
			.build()
	}

	single {
		Retrofit.Builder()
			.client(get<OkHttpClient>().newBuilder().readTimeout(35, TimeUnit.SECONDS).build())
			.baseUrl("https://www.apkmirror.com")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(ApkMirrorService::class.java)
	}

	single {
		val prefs: Prefs = get()
		val githubClient = get<OkHttpClient>().newBuilder()
			.addInterceptor { chain ->
				val token = prefs.githubToken.get()
				val request = if (token.isNotBlank()) {
					chain.request().newBuilder()
						.header("Authorization", "token $token")
						.build()
				} else {
					chain.request()
				}
				chain.proceed(request)
			}
			.build()
		Retrofit.Builder()
			.client(githubClient)
			.baseUrl("https://api.github.com")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(GitHubService::class.java)
	}

	single {
		Retrofit.Builder()
			.client(get())
			.baseUrl("https://gitlab.com")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(GitLabService::class.java)
	}

	single {
		// Dedicated client with a hard callTimeout. F-Droid streams a ~10MB index and parses
		// it with a blocking read; the coroutine-level 90s per-source cap (withTimeoutOrNull)
		// cannot interrupt that blocking read, and if the connection trickles bytes slower than
		// the 20s idle readTimeout the fetch can hang until the app is force-killed. callTimeout
		// bounds the ENTIRE call at the socket layer, so a stalled fetch aborts (source shows no
		// updates) instead of getting stuck. Also covers IzzyOnDroid (same service) and Search.
		Retrofit.Builder()
			// 85 s, not 60 (build 188): the whole 16.5 MB index took 66 s from one address, and
			// that full download is now once a day — after it an unchanged index is a 304 — so it
			// has to be allowed to finish. Still under the 90 s the check gives each source.
			.client(get<OkHttpClient>().newBuilder().callTimeout(85, TimeUnit.SECONDS).build())
			.baseUrl("https://f-droid.org/repo/")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(FdroidService::class.java)
	}

	single {
		val client = OkHttpClient.Builder()
			.connectionPool(get())
			.cache(get())
			.connectTimeout(15, TimeUnit.SECONDS)
			.readTimeout(20, TimeUnit.SECONDS)
			.addUserAgentInterceptor(AptoideRepository.UserAgent)
			.build()

		Retrofit.Builder()
			.client(client)
			.baseUrl("https://ws75.aptoide.com/api/7/")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(AptoideService::class.java)
	}

	single {
		// APKPure labels its refusals gzip although they are empty: HTTP 555, Content-Length 0,
		// Content-Encoding gzip. OkHttp then unzips nothing, and the EOFException that throws comes
		// before the status is ever read — so the check said "EOFException: null" instead of 555,
		// and the 555 retry never ran (build 188, from the head unit's log). With no body there is
		// nothing to decode; the header goes, and the refusal arrives as the HTTP error it is.
		val apkPureClient = get<OkHttpClient>().newBuilder()
			.addNetworkInterceptor { chain ->
				val response = chain.proceed(chain.request())
				if (response.header("Content-Length") == "0" && response.header("Content-Encoding") != null) {
					response.newBuilder().removeHeader("Content-Encoding").build()
				} else {
					response
				}
			}
			.build()
		Retrofit.Builder()
			.client(apkPureClient)
			.baseUrl("https://tapi.pureapk.com/")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(ApkPureService::class.java)
	}

	single { RuStoreSession(get(), get()) }

	single {
		// Every RuStore call carries a signed session; see RuStoreSession for why (an unsigned
		// caller is served a stale catalogue, and since August 2026 is often refused outright
		// with HTTP 419). A 419 means the session was rejected or expired, so it is rebuilt once
		// and the request retried. If the handshake fails we still send the plain header, which
		// yields older data rather than no data at all.
		val session: RuStoreSession = get()
		val ruStoreClient = get<OkHttpClient>().newBuilder()
			.addInterceptor { chain ->
				// Which device the call is made as (build 186): slot 0 unless the call names one in
				// the internal header, which is taken off before the request leaves.
				val original = chain.request()
				val slot = original.header(RuStoreSession.SLOT_HEADER)?.toIntOrNull() ?: 0
				fun sign(current: RuStoreSession.Session?) = original.newBuilder()
					.removeHeader(RuStoreSession.SLOT_HEADER)
					.apply { session.headers(current).forEach { (k, v) -> header(k, v) } }
					.build()

				val response = chain.proceed(sign(session.current(slot)))
				if (response.code == 419) {
					response.close()
					chain.proceed(sign(session.refresh(slot)))
				} else {
					response
				}
			}
			.build()
		Retrofit.Builder()
			.client(ruStoreClient)
			.baseUrl("https://backapi.rustore.ru/")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(RuStoreService::class.java)
	}

	single {
		val pool: ConnectionPool = get()
		// No HTTP cache for Downloader clients — APKs are large one-time downloads, caching wastes disk space
		val client = OkHttpClient.Builder().connectionPool(pool).followRedirects(true).connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
		val auroraClient = OkHttpClient.Builder().connectionPool(pool).followRedirects(true).connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).addUserAgentInterceptor("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/121.0.0.0 Safari/537.36").build()
		val apkPureClient = OkHttpClient.Builder().connectionPool(pool).followRedirects(true).connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).addUserAgentInterceptor("APKPure/3.19.39 (Aegon)").build()
		val dir = File(androidContext().cacheDir, "downloads").apply { mkdirs() }
		Downloader(client, apkPureClient, auroraClient, dir)
	}

	single {
		ApkMirrorRepository(
			get(), get(), androidContext().packageManager,
			// Search reads APKMirror's site pages, under a name of its own (build 181): the API's
			// "APKUpdater-v" and the downloads' "APKUpdater-Download-v" stay apart, so a block on
			// one leaves the others standing. Added after the shared client's own name, so it wins.
			get<OkHttpClient>().newBuilder()
				.addUserAgentInterceptor("APKUpdater-Search-v" + BuildConfig.VERSION_NAME)
				.build()
		)
	}

	// APKMirror's download chain (util/ApkMirrorDownload.kt): its own client, because download.php
	// must be read as a redirect rather than followed, and the shared one caches pages that are
	// single-use keys. The User-Agent is set per request there, and it is our own.
	// HTTP/1.1 only (build 183): since 2026-10-11 Cloudflare answers APKMirror's app pages over
	// HTTP/2 with its challenge for any client that is not a browser, and over HTTP/1.1 with the
	// page — same address, same name, alternating requests (measured from the PC). Nothing is
	// disguised: the request still says "APKUpdater-Download", so APKMirror can refuse it by name.
	single { ApkMirrorWebViewResolver(androidContext()) }

	single {
		ApkMirrorDownload(
			OkHttpClient.Builder()
				.connectionPool(get())
				.protocols(listOf(Protocol.HTTP_1_1))
				.followRedirects(false)
				.followSslRedirects(false)
				.connectTimeout(15, TimeUnit.SECONDS)
				.readTimeout(30, TimeUnit.SECONDS)
				.build(),
			get()
		)
	}

	single { AppsRepository(get(), get()) }

	single { GitHubRepository(get(), get(), get(), get()) }

	single { GitLabRepository(get(), get()) }

	single { ApkPureRepository(get(), get(), get()) }

	single { AptoideRepository(get(), get(), get()) }

	single { PlayRepository(get(), get()) }

	single { RuStoreRepository(get(), get()) }

	single {
		// AppGallery answers its own client and nothing else, so the request carries the store
		// app's User-Agent. Added on top of the shared client, whose own UA interceptor runs
		// first and is then overwritten by this one — network interceptors run in the order they
		// were added, and both use header() to replace.
		val appGalleryClient = get<OkHttpClient>().newBuilder()
			.addUserAgentInterceptor(AppGallerySession.USER_AGENT)
			.build()
		Retrofit.Builder()
			.client(appGalleryClient)
			// Every call passes its own @Url — the host depends on the zone the handshake
			// reports — but Retrofit insists on a base, so this is the one the handshake starts
			// from anyway.
			.baseUrl("https://store-dre.hispace.dbankcloud.com/")
			.addConverterFactory(GsonConverterFactory.create(get()))
			.build()
			.create(AppGalleryService::class.java)
	}

	single { AppGallerySession(get(), get(), androidContext()) }

	single { AppGalleryRepository(get(), get(), get(), get()) }

	single(named("main")) { FdroidRepository(get(), "https://f-droid.org/repo/", FdroidSource, get()) }

	single(named("izzy")) { FdroidRepository(get(), "https://apt.izzysoft.de/fdroid/repo/", IzzySource, get()) }

	single { WatchList(androidContext(), get()) }

	single { UpdatesRepository(get(), get(), get(), get(named("main")), get(named("izzy")), get(), get(), get(), get(), get(), get(), get(), get()) }

	single { SearchRepository(get(), get(named("main")), get(named("izzy")), get(), get(), get(), get(), get(), get(), get(), get()) }

	single { KryptoBuilder.nocrypt(get(), androidContext().getString(R.string.app_name)) }

	single { Prefs(get(), androidContext().isAndroidTv(), androidContext().countrySignals().inRussia) }

	single { UpdatesNotification(get()) }

	single { Clipboard(androidContext()) }

	single { SessionInstaller(get(), get(), get()) }

	single { SnackBar() }

	single { Badger() }

	single { Themer(get()) }

	single { Stringer(androidContext()) }

	single { InstallLog() }

	single { BackgroundInstaller(androidContext(), get(), get(), get()) }

	single { PlayClientProvider(androidContext(), get()) }

	viewModel { MainViewModel(get()) }

	viewModel { AppsViewModel(get(), get(), get()) }

	viewModel { UpdatesViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), androidContext(), get(), get(), get(), get(), get(), get()) }

	viewModel { SettingsViewModel(get(), get(), WorkManager.getInstance(get()), get(), get(), get(), get(), androidContext(), get(), get(), get(), get()) }

	viewModel { SearchViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), androidContext(), get(), get(), get(), get()) }

}
