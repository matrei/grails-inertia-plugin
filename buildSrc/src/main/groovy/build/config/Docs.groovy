package build.config

import groovy.transform.CompileStatic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.CopySpec
import org.gradle.api.tasks.Sync

/**
 * Generates the documentation into build/site with ./gradlew docs: the reference
 * documentation of the docs project and the Groovy API documentation of the plugin (gapi).
 */
@CompileStatic
class Docs implements Plugin<Project> {

    private static final String DOCS_PROJECT = ':grails-inertia-docs'

    @Override
    void apply(Project project) {
        final docsLayout = project.project(DOCS_PROJECT).layout
        project.tasks.register('docs', Sync) { sync ->
            sync.description = 'Generates the reference and the API documentation into build/site'
            sync.group = 'documentation'
            sync.dependsOn("${DOCS_PROJECT}:asciidoctor")
            sync.from(docsLayout.buildDirectory.dir('docs'))
            sync.from(project.tasks.named('groovydoc')) { CopySpec spec ->
                spec.into('gapi')
            }
            // The deploy-github-pages action of Grails publishes a ghpages.html as the index page of the gh-pages branch
            sync.from(docsLayout.projectDirectory.file('src/docs/index.tmpl')) { CopySpec spec ->
                spec.rename('index.tmpl', 'ghpages.html')
            }
            sync.into(project.layout.buildDirectory.dir('site'))
        }
    }
}
