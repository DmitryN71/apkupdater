package com.apkupdater.data.github

import java.util.UUID

enum class GitProvider { GITHUB, GITLAB }

data class CustomGitRepo(
	val platform: GitProvider = GitProvider.GITHUB,
	val user: String = "",
	val repo: String = "",
	val packageName: String = "",
	val installedPackageName: String = "",
	val id: String = UUID.randomUUID().toString(),
	// Nullable because Gson fills fields absent from older persisted prefs/exports with null.
	val releaseInclude: String? = null,
	val releaseExclude: String? = null
)

/** Splits a comma-separated keyword filter into trimmed, non-empty terms. */
internal fun parseFilterTerms(raw: String?): List<String> =
	raw.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

/**
 * Decides whether a GitHub/GitLab release passes the catalogue [nameFilter] and optional
 * user-configured [include] / [exclude] text filters.
 *
 * - [include] and [exclude] accept plain case-insensitive keywords (comma-separated for multiple)
 *   and match against both the release title ([releaseName]) and tag ([tagName]).
 * - An explicit user [include] replaces the catalogue [nameFilter] so the user can override a
 *   built-in channel rule; [exclude] always applies on top.
 */
internal fun matchesReleaseFilter(
	releaseName: String?,
	tagName: String,
	nameFilter: Regex? = null,
	include: String? = null,
	exclude: String? = null
): Boolean {
	val name = releaseName.orEmpty()
	val haystack = if (name.isBlank()) tagName else "$name $tagName"
	val includeTerms = parseFilterTerms(include)
	val excludeTerms = parseFilterTerms(exclude)

	if (includeTerms.isNotEmpty()) {
		if (includeTerms.none { haystack.contains(it, ignoreCase = true) }) return false
	} else if (nameFilter != null) {
		if (!nameFilter.containsMatchIn(name)) return false
	}

	if (excludeTerms.any { haystack.contains(it, ignoreCase = true) }) return false
	return true
}

/** Compact summary of active include/exclude filters for the Custom Repositories list subtitle. */
internal fun formatRepoSubtitle(
	installedPackageName: String?,
	releaseInclude: String?,
	releaseExclude: String?
): String? {
	val parts = mutableListOf<String>()
	val pkg = installedPackageName.orEmpty().trim()
	if (pkg.isNotEmpty()) parts += pkg
	val inc = parseFilterTerms(releaseInclude)
	if (inc.isNotEmpty()) parts += "+${inc.joinToString(", ")}"
	val exc = parseFilterTerms(releaseExclude)
	if (exc.isNotEmpty()) parts += "-${exc.joinToString(", ")}"
	return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

fun parseRepoUrl(url: String): CustomGitRepo? {
	val cleaned = url
		.removePrefix("https://")
		.removePrefix("http://")
		.removePrefix("www.")
		.trimEnd('/')

	val parts = cleaned.split("/")
	if (parts.size < 3) return null

	val host = parts[0].lowercase()
	val user = parts[1]
	val repo = parts[2]

	if (user.isBlank() || repo.isBlank()) return null

	val platform = when {
		host.contains("github") -> GitProvider.GITHUB
		host.contains("gitlab") -> GitProvider.GITLAB
		else -> return null
	}

	return CustomGitRepo(
		platform = platform,
		user = user,
		repo = repo,
		packageName = "$user/$repo"
	)
}

/**
 * A search query that names one repository, as the repositories it could be: a GitHub or GitLab
 * link gives exactly one, a bare `owner/repo` gives one per provider, anything else none.
 *
 * GitHub cannot be searched by Android package name — it knows nothing about package names, and
 * a project like Happ publishes only release files, no source to search through. Naming the
 * repository is the one reliable way in, so Search accepts it directly.
 */
fun parseRepoQuery(text: String): List<CustomGitRepo> {
	val q = text.trim()
	parseRepoUrl(q)?.let { return listOf(it.withoutGitSuffix()) }
	val match = Regex("^([\\w.-]+)/([\\w.-]+)$").find(q) ?: return emptyList()
	val (user, repo) = match.destructured
	return GitProvider.entries.map { CustomGitRepo(it, user, repo, "$user/$repo").withoutGitSuffix() }
}

/** A clone URL ends in `.git`; the API wants the bare name. */
private fun CustomGitRepo.withoutGitSuffix(): CustomGitRepo {
	val bare = repo.removeSuffix(".git")
	return if (bare == repo) this else copy(repo = bare, packageName = "$user/$bare")
}
