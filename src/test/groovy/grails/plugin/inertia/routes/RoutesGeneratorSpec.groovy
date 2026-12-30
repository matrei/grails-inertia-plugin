package grails.plugin.inertia.routes

import java.nio.file.Files
import java.nio.file.Path

import org.springframework.core.env.MapPropertySource
import org.springframework.core.env.StandardEnvironment
import spock.lang.Specification
import spock.lang.TempDir

import grails.testing.web.UrlMappingsUnitTest

class RoutesGeneratorSpec extends Specification implements UrlMappingsUnitTest<GeneratorTestUrlMappings> {

    @TempDir
    Path directory

    Path output

    void setup() {
        mockController(BookController)
        output = directory.resolve('generated/routes.js')
    }

    void 'the routes of the controllers of the application are written'() {

        when:
            final written = generator().generate(output)

        then:
            written
            text.contains('export const BookController = {')
            text.contains('"update": route("/book/update/{id?}", ["put"])')
    }

    void 'the module is only written when the routes have changed'() {

        given: 'a module that is up to date'
            generator().generate(output)

        expect: 'it is not written again'
            !generator().generate(output)

        and: 'it is written when there is a new controller'
            generator().generate(output, [author: [index: 'GET']])
    }

    void 'the routes of a controller that is not part of the application yet are written'() {

        when: 'generating the routes with a new controller'
            generator().generate(output, [author: [index: 'GET', save: 'POST']])

        then: 'its actions have their methods'
            text.contains('export const AuthorController = {')
            text.contains('"index": route("/author/index/{id?}", ["get"])')
            text.contains('"save": route("/author/save/{id?}", ["post"])')

        and: 'the controllers of the application have theirs'
            text.contains('"update": route("/book/update/{id?}", ["put"])')
    }

    void 'a controller of the application takes precedence over a new one with its name'() {

        when:
            generator().generate(output, [book: [other: 'POST', update: 'POST']])

        then:
            text.contains('"update": route("/book/update/{id?}", ["put"])')
            !text.contains('"other"')
    }

    void 'the routes have the context path and are filtered'() {

        when:
            generator('server.servlet.context-path': '/shop', 'inertia.routes.except': 'book.update').generate(output)

        then:
            text.contains('export const contextPath = "/shop"')
            text.contains('"index"')
            !text.contains('"update"')
    }

    private RoutesGenerator generator(Map<String, Object> config = [:]) {
        final environment = new StandardEnvironment()
        environment.propertySources.addFirst(new MapPropertySource('test', config))
        new RoutesGenerator(urlMappingsHolder, grailsApplication, environment)
    }

    private String getText() {
        Files.readString(output)
    }
}

class GeneratorTestUrlMappings {

    static mappings = {
        "/$controller/$action?/$id?(.$format)?"()
    }
}

@grails.artefact.Artefact('Controller')
class BookController {

    static allowedMethods = [update: 'PUT']

    def index() {}

    def update() {}
}
