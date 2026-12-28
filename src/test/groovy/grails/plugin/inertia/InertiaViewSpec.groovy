package grails.plugin.inertia

import spock.lang.Specification

import grails.plugin.json.view.test.JsonViewTest

class InertiaViewSpec extends Specification implements JsonViewTest {

    void 'Test render a raw JSON view'() {

        given: 'An Inertia page'
            final inertiaPage = new InertiaPage(
                    component: 'HelloWorld',
                    props: [name: 'Mattias'],
                    url: '/helloworld',
                    version: '1'
            )

        when: 'A json view is rendered'
            final result = render(
                    view: '/inertia/json',
                    model: [inertiaPage: inertiaPage]
            )

        then: 'The json is correct'
            result.json.component == 'HelloWorld'
            result.json.props.name == 'Mattias'
            result.json.url == '/helloworld'
            result.json.version == '1'
    }

    void 'props and flash named like the arguments of g.render are rendered as data'() {

        given: 'a page with a prop and a flash message named template, and a prop named model'
            final inertiaPage = new InertiaPage(
                    component: 'Templates/Show',
                    props: [template: [id: 'card', name: 'Business card'], model: 'A4'],
                    url: '/templates/card',
                    version: '1',
                    flash: [template: 'Saved']
            )

        when: 'the json view is rendered'
            final result = render(
                    view: '/inertia/json',
                    model: [inertiaPage: inertiaPage]
            )

        then: 'they are rendered as data, and not taken for a template to render'
            result.json.props.template.id == 'card'
            result.json.props.template.name == 'Business card'
            result.json.props.model == 'A4'
            result.json.flash.template == 'Saved'
    }

    void 'optional page metadata is rendered only when present'() {

        given:
            final inertiaPage = new InertiaPage(
                    component: 'Users/Index',
                    props: [users: []],
                    url: '/users',
                    version: '1',
                    flash: [success: 'Saved'],
                    sharedProps: ['auth'],
                    clearHistory: true,
                    mergeProps: ['users'],
                    deferredProps: [default: ['permissions']],
                    encryptHistory: true,
                    preserveFragment: true,
                    matchPropsOn: ['posts.data.id'],
                    scrollProps: [posts: [pageName: 'page', nextPage: 2]],
                    onceProps: [profile: [prop: 'profile', expiresAt: null]]
            )

        when:
            final result = render(
                    view: '/inertia/json',
                    model: [inertiaPage: inertiaPage]
            )

        then:
            result.json.mergeProps == ['users']
            result.json.deferredProps.default == ['permissions']
            result.json.encryptHistory
            result.json.clearHistory
            result.json.preserveFragment
            result.json.flash.success == 'Saved'
            result.json.sharedProps == ['auth']
            result.json.matchPropsOn == ['posts.data.id']
            result.json.scrollProps.posts.nextPage == 2
            result.json.onceProps.profile.prop == 'profile'
    }

    void 'shared prop names are preserved independently from page props'() {
        given:
            final page = new InertiaPage(
                    component: 'Dashboard',
                    props: [auth: [name: 'controller'], notifications: []],
                    url: '/dashboard',
                    version: '1',
                    sharedProps: ['auth', 'notifications']
            )

        when:
            final result = render(
                    view: '/inertia/json',
                    model: [inertiaPage: page]
            )

        then:
            result.json.props.auth.name == 'controller'
            result.json.sharedProps == ['auth', 'notifications']
    }

    void 'the complete v3 page envelope is serialized'() {
        given:
            final page = new InertiaPage(
                    component: 'Feed/Index',
                    props: [posts: [data: [[id: 1]]]],
                    url: '/feed?page=1',
                    version: 'asset-version',
                    flash: [success: 'Loaded'],
                    clearHistory: true,
                    encryptHistory: true,
                    preserveFragment: true,
                    mergeProps: ['posts.data'],
                    prependProps: ['notifications'],
                    deepMergeProps: ['filters'],
                    matchPropsOn: ['posts.data.id'],
                    scrollProps: [posts: [pageName: 'page', nextPage: 2]],
                    deferredProps: [default: ['permissions']],
                    rescuedProps: ['analytics'],
                    sharedProps: ['auth'],
                    onceProps: [settings: [prop: 'settings', expiresAt: null]]
            )

        when:
            final result = render(
                    view: '/inertia/json',
                    model: [inertiaPage: page]
            )

        then:
            result.json.component == 'Feed/Index'
            result.json.props.posts.data[0].id == 1
            result.json.url == '/feed?page=1'
            result.json.version == 'asset-version'
            result.json.flash.success == 'Loaded'
            result.json.clearHistory
            result.json.encryptHistory
            result.json.preserveFragment
            result.json.mergeProps == ['posts.data']
            result.json.prependProps == ['notifications']
            result.json.deepMergeProps == ['filters']
            result.json.matchPropsOn == ['posts.data.id']
            result.json.scrollProps.posts.nextPage == 2
            result.json.deferredProps.default == ['permissions']
            result.json.rescuedProps == ['analytics']
            // Once: parsing the JSON keeps only the last of keys that are there twice
            result.jsonText.count('"rescuedProps"') == 1
            result.json.sharedProps == ['auth']
            result.json.onceProps.settings.prop == 'settings'
    }
}
