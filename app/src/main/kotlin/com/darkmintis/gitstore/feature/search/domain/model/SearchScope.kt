package com.darkmintis.gitstore.feature.search.domain.model

import com.darkmintis.gitstore.R

/** Which parts of a repository the query has to match. */
enum class SearchScope {
    /** Owner, name, description and topics. */
    All,
    Name,
    NameAndDescription;

    fun label(): Int = when (this) {
        All -> R.string.search_scope_all
        Name -> R.string.search_scope_name
        NameAndDescription -> R.string.search_scope_name_description
    }
}
