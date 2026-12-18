/*
 * Copyright 2026 Viktor Shchelochkov
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR GPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package extension.telement

import org.gradle.api.Project
import org.gradle.kotlin.dsl.DependencyHandlerScope

/**
 * Adds every `:telement:…:impl` module, as allFeaturesImpl does for `:features`, so that their bindings and nodes are
 * in the dependency graph.
 */
fun DependencyHandlerScope.allTelementImpl(project: Project) {
    project.rootProject.subprojects
        .filter { it.path.startsWith(":telement:") && it.path.endsWith(":impl") }
        .forEach { dependencies.add("implementation", it) }
}
