package com.apkupdater.data.gitlab


data class GitLabRelease(
    val name: String? = null,
    val tag_name: String,
    val description: String? = "",
    val assets: GitLabAssets,
    val author: GitLabAuthor,
    val released_at: String? = null
)
