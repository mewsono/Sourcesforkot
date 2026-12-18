package org.koitharu.kotatsu.parsers.modules.impl.novel

import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.config.MangaSourceConfig
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.Favicons
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaListFilterCapabilities
import org.koitharu.kotatsu.parsers.model.MangaListFilterOptions
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.modules.api.HostServicesV2
import org.koitharu.kotatsu.parsers.modules.api.SourceAuthV2
import org.koitharu.kotatsu.parsers.modules.api.SourceClientV2

/**
 * A deterministic demo source used to verify the signed-repository pipeline
 * end to end: add the repository link in Kaisoku, enable "Test Demo", browse,
 * open a title, read its chapters and pages.
 *
 * Content is static (no scraping) and covers are served by picsum.photos, so
 * the test does not depend on any manga site staying up. Replace the data
 * below with a real parser when you build your own sources.
 */
public class TestDemoClient(private val host: HostServicesV2) : SourceClientV2 {

	override val sourceId: String = SOURCE_ID
	override val sortOrders: Set<SortOrder> = setOf(SortOrder.POPULARITY, SortOrder.NEWEST)
	override val filterCapabilities = MangaListFilterCapabilities(isSearchSupported = true)
	override val config: MangaSourceConfig get() = host.config(SOURCE_ID)
	override val domainKey = ConfigKey.Domain(DOMAIN)
	override val domain: String = DOMAIN
	override val authorization: SourceAuthV2? = null
	override val supportsRelated: Boolean = false

	override fun configKeys(): List<ConfigKey<*>> = listOf(domainKey)

	override fun requestHeaders(): Headers = Headers.Builder().build()

	override fun intercept(chain: Interceptor.Chain) = chain.proceed(chain.request())

	override suspend fun getList(offset: Int, order: SortOrder, filter: MangaListFilter): List<Manga> {
		val query = filter.query?.trim().orEmpty()
		val all = if (query.isEmpty()) {
			DEMO
		} else {
			DEMO.filter { it.title.contains(query, ignoreCase = true) }
		}
		val sorted = when (order) {
			SortOrder.NEWEST -> all.sortedByDescending { it.id }
			else -> all
		}
		return sorted.drop(offset).take(PAGE_SIZE).map { it.toManga(host.source(SOURCE_ID)) }
	}

	override suspend fun getDetails(manga: Manga): Manga {
		val demo = DEMO.firstOrNull { it.id == manga.id } ?: return manga
		val source = host.source(SOURCE_ID)
		val chapters = (1..CHAPTERS_PER_TITLE).map { number ->
			MangaChapter(
				id = (demo.id * 31 + number),
				title = "Chapter $number",
				number = number.toFloat(),
				volume = 0,
				url = "title/${demo.slug}/chapter-$number",
				scanlator = null,
				uploadDate = 0L,
				branch = null,
				source = source,
			)
		}
		return demo.toManga(source).copy(chapters = chapters)
	}

	override suspend fun getPages(chapter: MangaChapter): List<MangaPage> {
		val source = host.source(SOURCE_ID)
		val seed = chapter.url.substringAfterLast('/').ifEmpty { "demo" }
		return (1..PAGES_PER_CHAPTER).map { index ->
			MangaPage(
				id = index.toLong(),
				url = "https://picsum.photos/seed/$seed-$index/800/1200",
				preview = null,
				source = source,
			)
		}
	}

	override suspend fun getPageUrl(page: MangaPage): String = page.url

	override suspend fun getFilterOptions(): MangaListFilterOptions = MangaListFilterOptions()

	override suspend fun getFavicons(): Favicons = Favicons.EMPTY

	override suspend fun getRelated(seed: Manga): List<Manga> = emptyList()

	override suspend fun resolveLink(link: HttpUrl): Manga? = null

	private data class Demo(
		val slug: String,
		val title: String,
		val description: String,
		val tags: List<String>,
		val state: MangaState,
	) {
		val id: Long get() = slug.hashCode().toLong()

		fun toManga(source: org.koitharu.kotatsu.parsers.model.MangaSource) = Manga(
			id = id,
			title = title,
			altTitles = emptySet(),
			url = "title/$slug",
			publicUrl = "https://$DOMAIN/title/$slug",
			rating = -1f,
			contentRating = ContentRating.SAFE,
			coverUrl = "https://picsum.photos/seed/$slug/600/800",
			tags = tags.mapTo(LinkedHashSet()) { MangaTag(it, it.lowercase(), source) },
			state = state,
			authors = emptySet(),
			largeCoverUrl = "https://picsum.photos/seed/$slug/900/1200",
			description = description,
			chapters = null,
			source = source,
		)
	}

	public companion object {
		public const val SOURCE_ID: String = "TESTDEMO"
		public const val DOMAIN: String = "testdemo.example"
		private const val PAGE_SIZE: Int = 20
		private const val CHAPTERS_PER_TITLE: Int = 5
		private const val PAGES_PER_CHAPTER: Int = 4

		private val DEMO: List<Demo> = listOf(
			Demo("neon-harbor", "Neon Harbor", "A courier crosses a flooded city of neon and debt.", listOf("Action", "Sci-Fi"), MangaState.ONGOING),
			Demo("paper-moons", "Paper Moons", "Two rival calligraphers duel under a paper sky.", listOf("Drama", "Historical"), MangaState.FINISHED),
			Demo("the-last-signal", "The Last Signal", "A radio operator hears a voice from a ship lost for decades.", listOf("Mystery", "Horror"), MangaState.ONGOING),
			Demo("garden-of-static", "Garden of Static", "A botanist tends plants that only grow in radio noise.", listOf("Fantasy", "Slice of Life"), MangaState.ONGOING),
			Demo("iron-and-ink", "Iron and Ink", "A blacksmith's daughter inherits a cursed printing press.", listOf("Adventure", "Fantasy"), MangaState.PAUSED),
			Demo("midnight-ramen", "Midnight Ramen", "A night-market chef solves small mysteries one bowl at a time.", listOf("Comedy", "Slice of Life"), MangaState.FINISHED),
		)
	}
}
