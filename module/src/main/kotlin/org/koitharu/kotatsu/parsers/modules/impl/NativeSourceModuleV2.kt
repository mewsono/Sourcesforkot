package org.koitharu.kotatsu.parsers.modules.impl

import okhttp3.HttpUrl
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.modules.api.HostServicesV2
import org.koitharu.kotatsu.parsers.modules.api.SourceAudienceV2
import org.koitharu.kotatsu.parsers.modules.api.SourceClientV2
import org.koitharu.kotatsu.parsers.modules.api.SourceDescriptor
import org.koitharu.kotatsu.parsers.modules.api.SourceModuleV2
import org.koitharu.kotatsu.parsers.modules.impl.novel.TestDemoClient

/**
 * Module entry point. The class name and package are fixed by the Kaisoku host:
 * it loads `org.koitharu.kotatsu.parsers.modules.impl.NativeSourceModuleV2`
 * from the module DEX. Keep this exact name.
 *
 * [catalogue] must return exactly the descriptors baked into the signed
 * manifest; the host verifies them against each other on load.
 */
public class NativeSourceModuleV2 : SourceModuleV2 {

	override fun catalogue(): List<SourceDescriptor> = listOf(
		SourceDescriptor(
			id = TestDemoClient.SOURCE_ID,
			title = "Test Demo",
			locale = "en",
			contentType = ContentType.MANGA,
			domains = listOf(TestDemoClient.DOMAIN),
			isBroken = false,
			isTextNovel = false,
			audience = SourceAudienceV2.SAFE,
		),
	)

	override fun create(sourceId: String, host: HostServicesV2): SourceClientV2 {
		require(sourceId == TestDemoClient.SOURCE_ID) { "Unknown source: $sourceId" }
		return TestDemoClient(host)
	}

	override suspend fun resolveLink(link: HttpUrl, host: HostServicesV2): Manga? = null
}
