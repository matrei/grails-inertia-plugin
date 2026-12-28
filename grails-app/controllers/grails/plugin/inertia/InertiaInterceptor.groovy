/*
 * Copyright 2022-present original authors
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
package grails.plugin.inertia

import groovy.json.JsonSlurper
import groovy.transform.CompileStatic
import groovy.util.logging.Slf4j

import org.springframework.http.HttpStatus

import grails.config.Config
import grails.core.support.GrailsConfigurationAware
import grails.util.Holders
import org.grails.web.util.WebUtils

import static Inertia.INERTIA_ATTRIBUTE_VERSION
import static Inertia.INERTIA_ATTRIBUTE_VITE
import static Inertia.INERTIA_ATTRIBUTE_VITE_ENTRY
import static Inertia.INERTIA_HEADER
import static Inertia.INERTIA_HEADER_LOCATION
import static Inertia.INERTIA_HEADER_REDIRECT
import static Inertia.INERTIA_HEADER_VERSION
import static Inertia.INERTIA_VIEW_HTML
import static Inertia.INERTIA_VIEW_JSON
import static grails.web.http.HttpHeaders.VARY

/**
 * Interceptor that implements Inertia functionality.
 *
 * @author Mattias Reichel
 * @since 1.0.0
 */
@Slf4j
@CompileStatic
class InertiaInterceptor implements GrailsConfigurationAware {

    private ViteConfig viteConfig
    private String manifestLocation
    private volatile String manifestHash = 'not yet calculated'
    private volatile ViteEntry viteEntry

    private static final String DEFAULT_MANIFEST_LOCATION = 'classpath:public/dist/.vite/manifest.json'
    private static final String CONTENT_TYPE_JSON = 'application/json;charset=utf-8'
    private static final String CONTENT_TYPE_HTML = 'text/html;charset=utf-8'

    InertiaInterceptor() {
        match(controller: '*')
    }

    boolean before() {

        // Set the assets version so the client can check if it has an old version loaded
        request.setAttribute(
                INERTIA_ATTRIBUTE_VERSION,
                manifestHash
        )

        true // Continue to process the request
    }

    boolean after() {

        if (Inertia.isCanceled) {
            return true
        }

        // Only a page that Inertia renders gets its content type: the other responses, such as the JSON of an API or a
        // file, keep their own
        if (isInertiaView) {
            setContentType()
        }
        setHeaders()

        if (isInertiaRequest) {
            // Check for asset version changes on GET requests
            if (isGetRequest && manifestShouldBeUsed && isAssetsOutOfDate) {
                log.debug(
                        'Inertia asset version has changed, notifying Inertia client ' +
                        'and aborting request processing to force full page reload!'
                )
                reflashData()
                header(
                        INERTIA_HEADER_LOCATION,
                        versionMismatchLocation
                )
                header(INERTIA_HEADER_VERSION, currentAssetVersion)
                removeInertiaResponseHeader()
                response.status = HttpStatus.CONFLICT.value()
                return false // Stop processing the request here and return the response
            }

            if (redirectWithFragmentShouldBeHandled) {
                header(INERTIA_HEADER_REDIRECT, response.getHeader('Location'))
                response.status = HttpStatus.CONFLICT.value()
                removeInertiaResponseHeader()
            }

            // Changes the status code during redirects, ensuring they are made as
            // GET requests, preventing "MethodNotAllowedHttpException" errors.
            if (methodNotAllowedShouldBePrevented) {
                response.status = HttpStatus.SEE_OTHER.value()
            }
        }

        if (isInertiaHtmlView) {
            // The page is a whole document: no layout, which grails-layout and grails-sitemesh3 would otherwise give a
            // view that names none when the application has a default one, such as layouts/application.gsp
            if (request.getAttribute(WebUtils.LAYOUT_ATTRIBUTE) == null) {
                request.setAttribute(WebUtils.LAYOUT_ATTRIBUTE, WebUtils.NONE_LAYOUT)
            }
            // The page loads the JavaScript from the Vite dev server, or the built assets of the entry in the manifest
            model.put(
                    INERTIA_ATTRIBUTE_VITE,
                    viteConfig
            )
            if (manifestShouldBeUsed) {
                model.put(
                        INERTIA_ATTRIBUTE_VITE_ENTRY,
                        loadViteEntry()
                )
            }
        }

        true // Continue to process the request
    }


    private void setContentType() {
        response.contentType =
                isInertiaRequest ?
                        CONTENT_TYPE_JSON :
                        CONTENT_TYPE_HTML
    }

    private void setHeaders() {
        // Only a page: the client takes a response with this header for one
        if (isInertiaRequest && isInertiaView) {
            header(
                    INERTIA_HEADER,
                    'true'
            )
        }
        response.addHeader(
                VARY,
                INERTIA_HEADER
        )
    }

    private ViteEntry loadViteEntry() {
        // The manifest is part of the built application, so it is loaded once. New assets come with a restart,
        // which gives a new asset version, and the clients on the old assets reload the page on their next visit.
        if (viteEntry == null) {
            synchronized (this) {
                if (viteEntry == null) {
                    final manifestBytes = Holders
                            .grailsApplication
                            .mainContext
                            .getResource(manifestLocation)
                            .inputStream
                            .bytes
                    final manifest = new JsonSlurper().parse(manifestBytes) as Map<String, Map<String, Object>>
                    // The asset version is the MD5 hash of the manifest, which changes with the built assets
                    manifestHash = manifestBytes.md5()
                    viteEntry = ViteEntry.from(manifest, viteConfig.entry)
                }
            }
        }
        viteEntry
    }

    /**
     * The built assets of the entry point, resolved from the Vite manifest when the dev server is not used.
     */
    ViteEntry getViteEntry() {
        loadViteEntry()
    }

    boolean getManifestShouldBeUsed() {
        !viteConfig.devServerEnabled
    }

    boolean getIsGetRequest() {
        'GET' == request.method
    }

    boolean getMethodNotAllowedShouldBePrevented() {
        isInertiaRequest &&
                response.status == HttpStatus.FOUND.value() &&
                request.method in ['PUT', 'PATCH', 'DELETE']
    }

    boolean getRedirectWithFragmentShouldBeHandled() {
        response.status in [HttpStatus.FOUND.value(), HttpStatus.SEE_OTHER.value()] &&
                response.getHeader('Location')?.contains('#') &&
                !Inertia.requestContext.prefetch
    }

    boolean getIsInertiaHtmlView() {
        modelAndView?.viewName == INERTIA_VIEW_HTML
    }

    boolean getIsInertiaView() {
        modelAndView?.viewName in [INERTIA_VIEW_HTML, INERTIA_VIEW_JSON]
    }

    boolean getIsInertiaRequest() {
        'true'.equalsIgnoreCase(request.getHeader(INERTIA_HEADER)?.trim())
    }

    boolean getIsAssetsCurrent() {
        def currentVersion = request.getAttribute(INERTIA_ATTRIBUTE_VERSION) as String
        def requestedVersion = request.getHeader(INERTIA_HEADER_VERSION) as String
        requestedVersion == currentVersion
    }

    String getCurrentAssetVersion() {
        request.getAttribute(INERTIA_ATTRIBUTE_VERSION) as String
    }

    String getVersionMismatchLocation() {
        Inertia.pageUrl
    }

    private void removeInertiaResponseHeader() {
        response.setHeader(INERTIA_HEADER, null)
    }

    private static void reflashData() {
        def flashData = new LinkedHashMap<String, Object>(Inertia.flash)
        if (!flashData.empty) Inertia.flash.putAll(flashData)
    }

    boolean getIsAssetsOutOfDate() {
        !isAssetsCurrent
    }

    @Override
    void setConfiguration(Config co) {
        // Resolve the entry from the manifest unless the JavaScript is served by the Vite dev server, so that a
        // missing manifest or entry fails the startup
        viteConfig = ViteConfig.from(co)
        if (manifestShouldBeUsed) {
            manifestLocation = co.getProperty(
                    'inertia.manifest.location',
                    String,
                    DEFAULT_MANIFEST_LOCATION
            )
            loadViteEntry()
        }
    }
}
