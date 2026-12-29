package com.apkupdater.data.github

import com.apkupdater.util.compareVersionNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseFilterAndVersionTest {

	@Test
	fun braveCatalogueEntriesSeparateAllThreeChannels() {
		val release = GitHubApps.single { it.packageName == "com.brave.browser" }
		val beta = GitHubApps.single { it.packageName == "com.brave.browser_beta" }
		val nightly = GitHubApps.single { it.packageName == "com.brave.browser_nightly" }

		val releaseTitle = "Release v1.102.73 (Chromium 160.0.8195.60)"
		val betaTitle = "Beta v1.103.58 (Chromium 160.0.8195.60)"
		val nightlyTitle = "Nightly v1.104.33 (Chromium 160.0.8195.60)"

		assertTrue(matchesReleaseFilter(releaseTitle, "v1.102.73", release.releaseNameFilter))
		assertFalse(matchesReleaseFilter(betaTitle, "v1.103.58", release.releaseNameFilter))
		assertFalse(matchesReleaseFilter(nightlyTitle, "v1.104.33", release.releaseNameFilter))

		assertFalse(matchesReleaseFilter(releaseTitle, "v1.102.73", beta.releaseNameFilter))
		assertTrue(matchesReleaseFilter(betaTitle, "v1.103.58", beta.releaseNameFilter))
		assertFalse(matchesReleaseFilter(nightlyTitle, "v1.104.33", beta.releaseNameFilter))

		assertFalse(matchesReleaseFilter(releaseTitle, "v1.102.73", nightly.releaseNameFilter))
		assertFalse(matchesReleaseFilter(betaTitle, "v1.103.58", nightly.releaseNameFilter))
		assertTrue(matchesReleaseFilter(nightlyTitle, "v1.104.33", nightly.releaseNameFilter))
	}

	@Test
	fun customIncludeAndExcludeFiltersWorkAcrossTitleAndTag() {
		// Exclude Nightly by title
		assertFalse(
			matchesReleaseFilter("Nightly v1.104.33", "v1.104.33", exclude = "nightly")
		)
		assertTrue(
			matchesReleaseFilter("Beta v1.103.58", "v1.103.58", exclude = "nightly")
		)

		// Multiple comma-separated terms match title or tag
		assertTrue(
			matchesReleaseFilter("", "v2.0.0-rc1", include = "beta, rc")
		)
		assertFalse(
			matchesReleaseFilter("", "v2.0.0-rc1", include = "beta, rc", exclude = "rc1")
		)

		// User include overrides catalogue nameFilter, while exclude still stacks
		val betaFilter = Regex("^Beta\\b", RegexOption.IGNORE_CASE)
		assertTrue(
			matchesReleaseFilter("Release v1.102.73", "v1.102.73", nameFilter = betaFilter, include = "Release")
		)
		assertFalse(
			matchesReleaseFilter("Beta v1.103.58", "v1.103.58", nameFilter = betaFilter, exclude = "1.103")
		)
	}

	@Test
	fun formatRepoSubtitleCombinesPackageAndFiltersCleanly() {
		assertEquals(
			"com.brave.browser_beta · +Beta · -Nightly",
			formatRepoSubtitle("com.brave.browser_beta", " Beta ", "Nightly")
		)
		assertEquals("+Beta, RC", formatRepoSubtitle("", "Beta,  RC", null))
		assertEquals("-Nightly", formatRepoSubtitle(null, "", "Nightly"))
		assertNull(formatRepoSubtitle("", null, "   "))
	}

	@Test
	fun compareVersionNamesDemotesHyphenatedYearMonthTagsAgainstSemver() {
		assertTrue(compareVersionNames("dropls-2026-12-update", "v0.9.58") < 0)
		assertTrue(compareVersionNames("v0.9.58", "dropls-2026-12-update") > 0)
		assertTrue(compareVersionNames("dropls-preview-2026-11", "v0.9.51") < 0)
		assertTrue(compareVersionNames("2026-12-28", "1.0.0") < 0)

		// Existing Apktool M 8-digit build stamp guard stays intact
		assertTrue(compareVersionNames("v2026072802", "2.4.0-261014") < 0)

		// Genuine dotted CalVer is unaffected
		assertTrue(compareVersionNames("2026.12.1", "2026.11.0") > 0)
		assertTrue(compareVersionNames("2026.12.1", "0.9.58") > 0)
	}
}
