package lv.max.loopfinder

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.delay
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModelOf
import org.koin.core.context.startKoin
import org.koin.dsl.module
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query

data class GifItem(val id: String, val title: String, val preview: String, val full: String)
data class GifPage(val items: List<GifItem>, val nextOffset: Int?)

interface GifRepository {
    suspend fun search(term: String, offset: Int): GifPage
}

internal interface GiphyService {
    @GET("v1/gifs/search")
    suspend fun search(
        @Query("api_key") key: String, @Query("q") term: String,
        @Query("offset") offset: Int, @Query("limit") limit: Int = 24,
        @Query("rating") rating: String = "g"
    ): GifResponse
}
internal data class GifResponse(val data: List<GifDto>?, val pagination: Pagination?)
internal data class GifDto(val id: String?, val title: String?, val images: Map<String, Rendition>?)
internal data class Rendition(val url: String?)
internal data class Pagination(val total_count: Int, val count: Int, val offset: Int)

internal class GiphyRepository(private val api: GiphyService, private val key: String) : GifRepository {
    override suspend fun search(term: String, offset: Int): GifPage {
        val response = api.search(key, term, offset)
        val rows = response.data.orEmpty()
        val items = rows.mapNotNull { row ->
            val id = row.id ?: return@mapNotNull null
            val preview = row.url("fixed_width") ?: row.url("original") ?: return@mapNotNull null
            GifItem(id, row.title?.takeIf { it.isNotBlank() } ?: "Untitled GIF", preview,
                row.url("original") ?: preview)
        }
        val count = response.pagination?.count ?: rows.size
        val next = (response.pagination?.offset ?: offset) + count
        return GifPage(items, next.takeIf {
            count > 0 && it in (offset + 1)..4999 &&
                (response.pagination?.let { p -> it < p.total_count } ?: (count == 24))
        })
    }

    private fun GifDto.url(name: String): String? =
        images?.get(name)?.url?.takeIf { it.startsWith("https://") }
}

internal class DemoRepository : GifRepository {
    override suspend fun search(term: String, offset: Int): GifPage {
        delay(150)
        val names = listOf("Orbit", "Bounce", "Pulse", "Chase", "Shimmer", "Float")
        val results = (0 until 36).map { index ->
            val shape = index % names.size
            val local = "file:///android_asset/loop_$shape.gif"
            GifItem("demo-$index", "${names[shape]} · Loop ${index + 1}", local, local)
        }.filter { it.title.contains(term, ignoreCase = true) || term.equals("demo", true) }
        val page = results.drop(offset).take(12)
        return GifPage(page, (offset + page.size).takeIf { it < results.size && page.isNotEmpty() })
    }
}

internal class ConfigurableRepository : GifRepository {
    private val offline = DemoRepository()
    private val service by lazy {
        Retrofit.Builder().baseUrl("https://api.giphy.com/")
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(GiphyService::class.java)
    }

    var key: String = BuildConfig.GIPHY_API_KEY
        private set
    fun configure(value: String) {
        key = value.ifBlank { BuildConfig.GIPHY_API_KEY }
    }
    override suspend fun search(term: String, offset: Int): GifPage =
        if (key.isBlank()) offline.search(term, offset) else GiphyRepository(service, key).search(term, offset)
}

class LoopApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@LoopApplication)
            modules(module {
                single<GifRepository> { ConfigurableRepository() }
                viewModelOf(::SearchViewModel)
            })
        }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components {
            if (Build.VERSION.SDK_INT >= 28) add(ImageDecoderDecoder.Factory())
            else add(GifDecoder.Factory())
        }.build()
}
