package grails.plugin.inertia.cli

import java.nio.file.Files
import java.nio.file.Path

import groovy.json.JsonSlurper
import spock.lang.Specification
import spock.lang.TempDir

import grails.testing.web.UrlMappingsUnitTest

class InertiaQuickstartCommandSpec extends Specification implements UrlMappingsUnitTest<QuickstartUrlMappings> {

    private static final String CONTROLLER = 'grails-app/controllers/com/example/WelcomeController.groovy'
    private static final String PAGE = 'src/main/javascript/Pages/Welcome.vue'
    private static final String ROUTES = 'src/main/javascript/routes.js'

    @TempDir
    Path baseDir

    InertiaQuickstartCommand command

    void setup() {
        command = new InertiaQuickstartCommand(applicationContext: applicationContext)
    }

    void 'the client and an example page are added to an application'() {

        when: 'setting up an application without a client'
            install()

        then: 'the files are created'
            [
                    'package.json', 'vite.config.js', '.gitignore', 'src/main/javascript/main.js', 'src/main/javascript/main.css',
                    'src/main/javascript/ssr.js', PAGE, ROUTES, CONTROLLER
            ].every { Files.size(baseDir.resolve(it)) > 0 }

        and: 'they have the name and the package of the application'
            json('package.json').name == 'myapp'
            text(CONTROLLER).startsWith('package com.example\n')

        and: 'no placeholders are left'
            files().every { !it.text.contains('@app.') }
    }

    void 'the package is an ES module, which the Vite plugin of Inertia requires'() {

        when:
            install()

        then:
            json('package.json').type == 'module'
    }

    void 'the application name #appName gives the package name #packageName'() {

        when: 'setting up an application with a name that npm may not accept'
            command.install(baseDir, appName, 'com.example')

        then: 'the package has a valid name'
            json('package.json').name == packageName

        where:
            appName    || packageName
            'my-app'   || 'my-app'
            'My App'   || 'my-app'
            '_private' || 'private'
            'Åäö'      || 'app'
    }

    void 'existing files are left as they are'() {

        given: 'an application with files of its own'
            write('package.json', '{"name": "mine"}')
            write(PAGE, '<template>Mine</template>')
            write(CONTROLLER, 'class WelcomeController {}')

        when: 'setting it up'
            install()

        then: 'they are unchanged'
            text('package.json') == '{"name": "mine"}'
            text(PAGE) == '<template>Mine</template>'
            text(CONTROLLER) == 'class WelcomeController {}'

        and: 'the missing files are created'
            text('vite.config.js')
    }

    void 'running the command again changes nothing'() {

        given: 'an application that is set up'
            install()
            final before = files().collectEntries { [(it): it.text] }

        when: 'setting it up again'
            install()

        then: 'the files are the same'
            files().collectEntries { [(it): it.text] } == before
    }

    void 'the generated files are added to a .gitignore that has some of them'() {

        given: 'a .gitignore without a line break at the end'
            write('.gitignore', 'build/\nnode_modules')

        when: 'setting up the application'
            install()

        then: 'the lines are kept, and only the missing ones are added'
            final lines = text('.gitignore').readLines()
            lines.take(2) == ['build/', 'node_modules']
            lines.count('node_modules') == 1
            lines.containsAll(['src/main/resources/public/dist', 'src/main/resources/ssr'])
    }

    void 'the routes are those of the actions of the example controller'() {

        given: 'an application that is set up'
            install()

        and: 'the actions of the controller, with their allowed methods'
            final controller = text(CONTROLLER)
            final actions = controller.findAll(/(?m)^    def (\w+)\(/) { it[1] }
            final allowedMethods = Eval.me(controller.find(/allowedMethods = (\[.*?\])/) { it[1] }) as Map<String, String>

        expect: 'a route for each of them'
            actions
            routes() == actions.collectEntries { [(it): (allowedMethods[it] ?: 'GET').toLowerCase()] }
    }

    void 'the page uses the routes of the example controller'() {

        given:
            install()

        when: 'looking up the actions the page uses'
            final used = text(PAGE).findAll(/WelcomeController\.(\w+)\(/) { it[1] }

        then: 'they all have a route'
            used
            routes().keySet().containsAll(used)
    }

    private void install() {
        command.install(baseDir, 'myapp', 'com.example')
    }

    /** The default method of each action in the routes module. */
    private Map<String, String> routes() {
        final welcome = text(ROUTES).find(/(?s)export const WelcomeController = \{(.*?)\n\}/) { it[1] }
        welcome.findAll(/"(\w+)": route\("[^"]*", \["(\w+)"/) { [it[1], it[2]] }.collectEntries { [(it[0]): it[1]] }
    }

    private List<File> files() {
        final files = [] as List<File>
        baseDir.toFile().eachFileRecurse { if (it.file) files << it }
        files
    }

    private Object json(String name) {
        new JsonSlurper().parseText(text(name))
    }

    private String text(String name) {
        baseDir.resolve(name).toFile().text
    }

    private void write(String name, String content) {
        final file = baseDir.resolve(name)
        Files.createDirectories(file.parent)
        Files.writeString(file, content)
    }
}

class QuickstartUrlMappings {

    static mappings = {
        "/$controller/$action?/$id?(.$format)?"()
    }
}
