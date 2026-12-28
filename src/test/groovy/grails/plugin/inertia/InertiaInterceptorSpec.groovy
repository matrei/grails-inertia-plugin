package grails.plugin.inertia

import org.springframework.web.servlet.ModelAndView
import spock.lang.Specification

import grails.testing.web.interceptor.InterceptorUnitTest
import grails.web.Controller
import org.grails.config.PropertySourcesConfig
import org.grails.web.util.GrailsApplicationAttributes
import org.grails.web.util.WebUtils

import static jakarta.servlet.http.HttpServletResponse.SC_CONFLICT
import static jakarta.servlet.http.HttpServletResponse.SC_FOUND
import static jakarta.servlet.http.HttpServletResponse.SC_OK

class InertiaInterceptorSpec extends Specification implements InterceptorUnitTest<InertiaInterceptor> {

    Closure doWithConfig() {
        { it.inertia.manifest.location = 'classpath:location/of/the/manifest.json' } as Closure
    }

    void 'the inertia interceptor matches all controller requests'() {

        when: 'a request comes in for any controller action'
            withRequest(controller: 'any')

        then: 'the interceptor matches'
            interceptor.doesMatch()
    }

    void 'the inertia interceptor does not match requests for assets'() {

        when: 'a request comes in for an asset'
            withRequest(uri: '/static/dist/main.js')

        then: 'the interceptor does not match'
            !interceptor.doesMatch()
    }

    void 'inertia #method requests from stale assets returns appropriately'(String action, String method, String location, int status) {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'an inertia request with an outdated asset version is handled'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', 'a value that is certain to be deemed as stale')
            request.forwardURI = location
            request.method = method
            withInterceptors(controller: 'test', action: action, httpMethod: method) {
                controller.index()
            }
            interceptor.after()

        then: 'the interceptor handles the request appropriately'
            response.getHeader('X-Inertia-Location') == location
            response.status == status

        where:
            action    | method    | location   || status
            'index'   | 'GET'     | ''         || SC_CONFLICT
            'testing' | 'GET'     | '/testing' || SC_CONFLICT
            'index'   | 'HEAD'    | null       || SC_OK
            'index'   | 'POST'    | null       || SC_OK
            'index'   | 'PUT'     | null       || SC_OK
            'index'   | 'DELETE'  | null       || SC_OK
            'index'   | 'CONNECT' | null       || SC_OK
            'index'   | 'OPTIONS' | null       || SC_OK
            'index'   | 'TRACE'   | null       || SC_OK
            'index'   | 'PATCH'   | null       || SC_OK
    }

    void 'inertia requests from stale assets get a plain conflict response'() {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'an inertia request with an outdated asset version is handled'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', 'a value that is certain to be deemed as stale')
            withInterceptors(controller: 'test', action: 'index') {
                controller.index()
            }
            interceptor.after()

        then: 'the status is set without sendError, which would commit the response and forward to the error page'
            response.status == SC_CONFLICT
            !response.committed
    }

    void 'outside development the page gets the built assets by default'() {

        given: 'the html view is rendered'
            final modelAndView = new ModelAndView(Inertia.INERTIA_VIEW_HTML, [:])
            request.setAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW, modelAndView)

        when: 'the interceptor handles the response'
            interceptor.after()

        then: 'the dev server is not used, and the entry resolved from the manifest is passed on'
            !(modelAndView.model[Inertia.INERTIA_ATTRIBUTE_VITE] as ViteConfig).devServerEnabled
            (modelAndView.model[Inertia.INERTIA_ATTRIBUTE_VITE_ENTRY] as ViteEntry).file == 'js/main-test.js'
    }

    void 'the html page gets no layout'() {

        given: 'the html view is rendered'
            request.setAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW, new ModelAndView(Inertia.INERTIA_VIEW_HTML, [:]))

        when: 'the interceptor handles the response'
            interceptor.after()

        then: 'the layout plugins give it none, also when the application has a default layout'
            request.getAttribute(WebUtils.LAYOUT_ATTRIBUTE) == WebUtils.NONE_LAYOUT
    }

    void 'a layout that the application chose for the html page is kept'() {

        given: 'the html view is rendered with a layout that the application chose'
            request.setAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW, new ModelAndView(Inertia.INERTIA_VIEW_HTML, [:]))
            request.setAttribute(WebUtils.LAYOUT_ATTRIBUTE, 'chosen')

        when: 'the interceptor handles the response'
            interceptor.after()

        then:
            request.getAttribute(WebUtils.LAYOUT_ATTRIBUTE) == 'chosen'
    }

    void 'other views keep the layout that the layout plugins find for them'() {

        given: 'a view that is not the html page'
            request.setAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW, new ModelAndView('/book/show', [:]))

        when: 'the interceptor handles the response'
            interceptor.after()

        then:
            request.getAttribute(WebUtils.LAYOUT_ATTRIBUTE) == null
    }

    void 'the configured entry is resolved from the manifest'() {

        when: 'the interceptor is configured with a custom entry'
            final interceptor = new InertiaInterceptor(configuration: new PropertySourcesConfig(
                    'inertia.manifest.location': 'classpath:location/of/the/manifest.json',
                    'inertia.vite.entry': 'src/main/js/app.ts'
            ))

        then: 'the built assets of that entry'
            interceptor.viteEntry.file == 'js/app-123.js'
    }

    void 'an entry missing from the manifest fails the configuration with an explanation'() {

        when: 'the interceptor is configured with an entry that is not in the manifest'
            new InertiaInterceptor(configuration: new PropertySourcesConfig(
                    'inertia.manifest.location': 'classpath:location/of/the/manifest.json',
                    'inertia.vite.entry': 'src/main/js/missing.ts'
            ))

        then: 'the failure says to build the assets or to use the dev server'
            final e = thrown(IllegalArgumentException)
            e.message.contains('Entry point [src/main/js/missing.ts] not found in the Vite manifest')
            e.message.contains("Build the assets, for example with 'vite build'")
            e.message.contains('inertia.vite.devServer.enabled')
    }

    void 'the asset version is the md5 hash of the manifest'() {

        when: 'a request comes in'
            interceptor.before()

        then: 'the asset version is the hash of the configured manifest file'
            request.getAttribute(Inertia.INERTIA_ATTRIBUTE_VERSION) == assetVersion
    }

    def 'version mismatch preserves the request query string and current version'() {
        given:
            final controller = mockController(TestController)
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', 'stale')
            request.requestURI = '/users'
            request.queryString = 'page=2&active=true'
            request.method = 'GET'
            interceptor.before()
            withInterceptors(controller: 'test', action: 'testing', httpMethod: 'GET') {
                controller.testing()
            }

        when:
            interceptor.after()

        then:
            response.status == SC_CONFLICT
            response.getHeader('X-Inertia-Location') == '/users?page=2&active=true'
            response.getHeader('X-Inertia-Version') == request.getAttribute(Inertia.INERTIA_ATTRIBUTE_VERSION)
            response.getHeader('X-Inertia') == null
    }

    def 'version mismatch reflashes data for the follow-up request'() {
        given:
            final controller = mockController(TestController)
            Inertia.flash.put('notice', 'Saved')
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', 'stale')
            request.method = 'GET'
            interceptor.before()
            withInterceptors(controller: 'test', action: 'testing', httpMethod: 'GET') {
                controller.testing()
            }

        when:
            interceptor.after()

        then:
            response.status == SC_CONFLICT
            Inertia.flash.get('notice') == 'Saved'
    }

    def 'Inertia request header matching ignores case and surrounding whitespace'() {
        given:
            request.addHeader('X-Inertia', ' TRUE ')

        expect:
            interceptor.isInertiaRequest
    }

    void 'the http headers are correct for html responses'() {

        given: 'a controller'
            mockController(TestController)

        when: 'a request for html is processed'
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                // The html view itself, as rendering it needs the template engine of the JSON views
                rendered(new ModelAndView(Inertia.INERTIA_VIEW_HTML, [:]))
            }
            interceptor.after()

        then: 'X-Inertia is one of the Vary header values'
            response.contentType.equalsIgnoreCase('text/html;charset=UTF-8')
            'X-Inertia' in response.getHeaders('Vary')
    }

    def 'the http headers are correct for json responses'() {
        given: 'a controller'
            final controller = mockController(TestController)

        when: 'a request for json is processed'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                rendered(controller.index())
            }
            interceptor.after()

        then: 'X-Inertia is one of the Vary header values'
            response.contentType.equalsIgnoreCase('application/json;charset=UTF-8')
            'X-Inertia' in response.getHeaders('Vary')
    }

    void 'a response that the action renders itself keeps its content type'() {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'its action renders JSON'
            withInterceptors(controller: 'test', action: 'api', httpMethod: 'GET') {
                controller.api()
            }
            interceptor.after()

        then: 'the response is still JSON, and not a page'
            response.contentType.startsWith('application/json')
            response.getHeader('X-Inertia') == null
    }

    void 'an Inertia request gets no X-Inertia header when the action renders no page'() {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'an Inertia request reaches an action that renders JSON'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', action: 'api', httpMethod: 'GET') {
                controller.api()
            }
            interceptor.after()

        then: 'the client does not take it for a page'
            response.contentType.startsWith('application/json')
            response.getHeader('X-Inertia') == null
            'X-Inertia' in response.getHeaders('Vary')
    }

    void 'a page that the action renders and does not return is rendered'() {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'its action renders a page with renderInertia, and then returns, as an action can with render'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', action: 'renderAndReturn', httpMethod: 'GET') {
                controller.renderAndReturn()
            }
            interceptor.after()

        then: 'the view of the request is the page, which Grails renders, and the response is a page'
            (request.getAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW) as ModelAndView).viewName == Inertia.INERTIA_VIEW_JSON
            response.contentType.startsWith('application/json')
            response.getHeader('X-Inertia') == 'true'
    }

    void 'a location visit gets no X-Inertia header'() {

        given: 'a controller'
            final controller = mockController(TestController)

        when: 'an Inertia request reaches an action that sends the client to another URL'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', action: 'external', httpMethod: 'GET') {
                controller.external()
            }
            interceptor.after()

        then: 'the response is the conflict with the location'
            response.status == SC_CONFLICT
            response.getHeader('X-Inertia-Location') == 'https://example.org'
            response.getHeader('X-Inertia') == null
    }

    def 'an Inertia partial request produces a filtered page response'() {
        given:
            final controller = mockController(TestController)
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            request.addHeader('X-Inertia-Partial-Component', 'partial')
            request.addHeader('X-Inertia-Partial-Data', 'users')

        when:
            withInterceptors(controller: 'test', action: 'partial', httpMethod: 'GET') {
                rendered(controller.partial())
            }
            interceptor.after()

        then:
            response.contentType.equalsIgnoreCase('application/json;charset=UTF-8')
            response.getHeader('X-Inertia') == 'true'
            'X-Inertia' in response.getHeaders('Vary')
    }

    def 'page factory accepts immutable resolved props when adding defaults'() {
        given:
            mockController(TestController)
            final holder = [:]

        when:
            withInterceptors(controller: 'test', action: 'testing', httpMethod: 'GET') {
                holder.page = InertiaResponseFactory.createPage(
                        'Dashboard',
                        [title: 'Dashboard']
                )
            }

        then:
            holder.page.props.title == 'Dashboard'
            holder.page.props.errors == []
    }

    def 'the page url includes the query string of the request'() {
        given: 'a request with a query string'
            mockController(TestController)
            request.requestURI = '/organizations'
            request.queryString = 'search=acme&trashed=with'
            final holder = [:]

        when: 'the page is created'
            withInterceptors(controller: 'test', action: 'testing', httpMethod: 'GET') {
                holder.page = InertiaResponseFactory.createPage('Organizations/Index', [:])
            }

        then: 'the url has the path and the query string, so that the browser history keeps the query'
            holder.page.url == '/organizations?search=acme&trashed=with'
    }

    def 'the page url of a request without a query string is its path'() {
        given: 'a request without a query string'
            mockController(TestController)
            request.requestURI = '/organizations'
            final holder = [:]

        when: 'the page is created'
            withInterceptors(controller: 'test', action: 'testing', httpMethod: 'GET') {
                holder.page = InertiaResponseFactory.createPage('Organizations/Index', [:])
            }

        then: 'the url is the path'
            holder.page.url == '/organizations'
    }

    def 'canceling Inertia request works'() {
        given: 'a controller'
            final controller = mockController(TestController)

        when: 'a request for json is processed'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                controller.index()
                // Canceled in the action, before the interceptor handles the response
                request.setAttribute(Inertia.INERTIA_ATTRIBUTE_CANCEL_INERTIA, true)
            }
            interceptor.after()

        then: 'no inertia response headers are set'
            ! response.containsHeader('X-Inertia')
            ! ('X-Inertia' in response.getHeaders('Vary'))
    }

    def 'canceling Inertia request with Inertia.cancel() works'() {
        given: 'a controller'
            final controller = mockController(TestController)

        when: 'a request for json is processed'
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                controller.cancelInertiaAction()
            }
            interceptor.after()

        then: 'no inertia response headers are set'
            ! response.containsHeader('X-Inertia')
            ! ('X-Inertia' in response.getHeaders('Vary'))
    }

    def 'page history controls are exposed through the Inertia facade'() {
        given:
            final controller = mockController(TestController)
            request.addHeader('X-Inertia', true)
            request.addHeader('X-Inertia-Version', assetVersion)

        when:
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                controller.pageControlsAction()
            }

        then:
            request.getAttribute(Inertia.INERTIA_ATTRIBUTE_CLEAR_HISTORY)
            request.getAttribute(Inertia.INERTIA_ATTRIBUTE_ENCRYPT_HISTORY)
            request.getAttribute(Inertia.INERTIA_ATTRIBUTE_PRESERVE_FRAGMENT)
    }

    def 'redirects with fragments use the Inertia redirect header'() {
        given:
            final controller = mockController(TestController)
            request.addHeader('X-Inertia', true)
            request.method = 'GET'
            interceptor.before()
            request.addHeader('X-Inertia-Version', request.getAttribute(Inertia.INERTIA_ATTRIBUTE_VERSION))
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                controller.index()
            }
            response.setHeader('Location', '/users#details')
            response.status = 302

        when:
            interceptor.after()

        then:
            response.status == SC_CONFLICT
            response.getHeader('X-Inertia-Redirect') == '/users#details'
    }

    def 'prefetch redirects with fragments are not converted'() {
        given:
            final controller = mockController(TestController)
            request.addHeader('X-Inertia', true)
            request.addHeader('Purpose', 'prefetch')
            request.method = 'GET'
            interceptor.before()
            request.addHeader('X-Inertia-Version', request.getAttribute(Inertia.INERTIA_ATTRIBUTE_VERSION))
            withInterceptors(controller: 'test', httpMethod: 'GET') {
                controller.index()
            }
            response.setHeader('Location', '/users#details')
            response.status = 302

        when:
            interceptor.after()

        then:
            response.status == SC_FOUND
            response.getHeader('Location') == '/users#details'
            response.getHeader('X-Inertia-Redirect') == null
    }

    // The MD5 hash of the manifest configured in doWithConfig, which the interceptor uses as the asset version
    private static String getAssetVersion() {
        InertiaInterceptorSpec.getResource('/location/of/the/manifest.json').bytes.md5()
    }

    /** Passes the view of the action on to the interceptor, as Grails does in a request */
    private void rendered(ModelAndView modelAndView) {
        request.setAttribute(GrailsApplicationAttributes.MODEL_AND_VIEW, modelAndView)
    }
}

@Controller
class TestController {

    def index() {
        renderInertia('index', [hello: 'world'])
    }

    def cancelInertiaAction() {
        Inertia.cancel()
        render('cancelInertiaAction')
    }

    def pageControlsAction() {
        Inertia.clearHistory()
        Inertia.encryptHistory()
        Inertia.preserveFragment()
        renderInertia('controls')
    }

    def partial() {
        renderInertia('partial', [
                users: ['Mattias'],
                companies: ['Acme']
        ])
    }

    def testing() {
        renderInertia('testing')
    }

    def api() {
        render(text: '{"hello":"world"}', contentType: 'application/json')
    }

    def external() {
        Inertia.location('https://example.org')
    }

    def renderAndReturn() {
        renderInertia('rendered', [hello: 'world'])
        return
    }
}
