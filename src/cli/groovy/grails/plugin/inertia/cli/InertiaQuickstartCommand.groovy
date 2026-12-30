/*
 * Copyright 2026-present original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package grails.plugin.inertia.cli

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

import groovy.transform.CompileStatic

import org.apache.grails.core.cli.ApplicationCommand
import org.apache.grails.core.cli.ExecutionContext

import grails.plugin.inertia.routes.RoutesGenerator

/**
 * Sets up the client of an application with Vue 3 and Vite, and adds a page that shows that it works.
 *
 * <p>Run it with {@code ./gradlew inertiaQuickstart}. Files that already exist are left as they are.</p>
 *
 * @since 4.2
 */
@CompileStatic
class InertiaQuickstartCommand implements ApplicationCommand {

    private static final String TEMPLATES = '/inertia/quickstart/'
    private static final List<String> CLIENT_FILES = [
            'package.json',
            'vite.config.js',
            'src/main/javascript/main.js',
            'src/main/javascript/main.css',
            'src/main/javascript/ssr.js',
            'src/main/javascript/Pages/Welcome.vue'
    ]
    private static final String ROUTES = 'src/main/javascript/routes.js'
    /** The actions of WelcomeController, which isn't compiled yet when its routes are generated. */
    private static final Map<String, Map<String, String>> CONTROLLERS = [
            welcome: [index: 'GET', save: 'POST', toggle: 'PUT', delete: 'DELETE']
    ]
    private static final List<String> IGNORED_FILES = [
            'node_modules',
            'src/main/resources/public/dist',
            'src/main/resources/ssr'
    ]

    final String description = 'Sets up the client with Vue 3 and Vite, and adds an example page'

    /** Read by Grails: the command only writes files, so it doesn't need the application's BootStrap. */
    final Boolean skipBootstrap = true

    @Override
    boolean handle(ExecutionContext executionContext) {
        final config = applicationContext.environment
        install(
                executionContext.baseDir.toPath(),
                config.getProperty('info.app.name', 'app'),
                config.getProperty('grails.codegen.defaultPackage', 'app')
        )
        println('''
            Next steps:
              npm install
              npm run serve        (in a terminal of its own)
              ./gradlew bootRun
            Then open http://localhost:8080/welcome

            Run ./gradlew inertiaRoutes when you have changed the actions of your controllers.
        '''.stripIndent())
        true
    }

    /**
     * Writes the files that don't exist yet.
     *
     * @param baseDir the directory of the application
     * @param appName the name of the application
     * @param appPackage the package of the example controller
     */
    void install(Path baseDir, String appName, String appPackage) {
        final tokens = ['@app.name@': npmName(appName), '@app.package@': appPackage]

        CLIENT_FILES.each { write(baseDir, it, template(it, tokens)) }
        write(
                baseDir,
                "grails-app/controllers/${appPackage.replace('.', '/')}/WelcomeController.groovy",
                template('WelcomeController.groovy', tokens)
        )
        final generated = RoutesGenerator.forApplicationContext(applicationContext).generate(baseDir.resolve(ROUTES), CONTROLLERS)
        println("  ${generated ? 'created' : 'exists '}  $ROUTES")
        ignoreGeneratedFiles(baseDir.resolve('.gitignore'))
    }

    private static void write(Path baseDir, String name, String content) {
        final file = baseDir.resolve(name)
        if (Files.exists(file)) {
            println("  exists   $name")
            return
        }
        Files.createDirectories(file.parent)
        Files.writeString(file, content, StandardCharsets.UTF_8)
        println("  created  $name")
    }

    private static void ignoreGeneratedFiles(Path gitignore) {
        final content = Files.exists(gitignore) ? Files.readString(gitignore, StandardCharsets.UTF_8) : ''
        final missing = IGNORED_FILES - content.readLines()*.trim()
        if (missing) {
            final separator = content && !content.endsWith('\n') ? '\n' : ''
            Files.writeString(gitignore, "$content$separator\n### Inertia.js ###\n${missing.join('\n')}\n", StandardCharsets.UTF_8)
            println('  updated  .gitignore')
        }
    }

    private static String template(String name, Map<String, String> tokens) {
        final source = InertiaQuickstartCommand.getResourceAsStream(TEMPLATES + name).getText('UTF-8')
        tokens.inject(source) { String text, String token, String value -> text.replace(token, value) }
    }

    /** The name in package.json may only have lower case letters, digits and some punctuation. */
    private static String npmName(String appName) {
        appName.toLowerCase(Locale.ROOT).replaceAll(/[^a-z0-9._-]+/, '-').replaceAll(/^[._-]+/, '') ?: 'app'
    }
}
