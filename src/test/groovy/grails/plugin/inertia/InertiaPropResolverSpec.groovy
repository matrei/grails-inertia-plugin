package grails.plugin.inertia

import spock.lang.Specification

class InertiaPropResolverSpec extends Specification {

    def 'full visits resolve regular and always props and announce deferred props'() {
        given:
            var evaluated = false
            final model = [
                    title: 'Users',
                    users: { evaluated = true; ['Mattias'] },
                    optional: InertiaProp.optional { throw new AssertionError((Object) 'must not evaluate') },
                    errors: InertiaProp.always([:]),
                    permissions: InertiaProp.deferred { ['read'] },
                    teams: InertiaProp.deferred({ ['admin'] }, 'sidebar')
            ]

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    model,
                    new InertiaRequestContext()
            )

        then:
            result.props.title == 'Users'
            result.props.users == ['Mattias']
            evaluated
            result.props.errors == [:]
            result.props.optional == null
            result.props.permissions == null
            result.deferredProps == [default: ['permissions'], sidebar: ['teams']]
    }

    def 'partial reload evaluates only selected props and always props'() {
        given:
            var excludedEvaluated = false
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialData: ['users']
            )
            final model = [
                    users: { ['Mattias'] },
                    companies: { excludedEvaluated = true; ['Acme'] },
                    errors: InertiaProp.always([invalid: 'value']),
                    optional: InertiaProp.optional { ['optional'] }
            ]

        when:
            final result = InertiaPropResolver.resolve('Users/Index', model, context)

        then:
            result.props.users == ['Mattias']
            result.props.errors == [invalid: 'value']
            result.props.optional == null
            result.props.companies == null
            !excludedEvaluated
    }

    def 'partial except removes selected props'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialExcept: ['companies']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [users: ['Mattias'], companies: ['Acme']],
                    context
            )

        then:
            result.props == [users: ['Mattias']]
    }

    def 'partial headers for another component do not filter props'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Dashboard',
                    partialData: ['users']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [users: ['Mattias'], companies: ['Acme']],
                    context
            )

        then:
            result.props == [users: ['Mattias'], companies: ['Acme']]
    }

    def 'merge and once props produce protocol metadata'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialData: ['users', 'notifications', 'settings', 'profile']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [
                            users: InertiaProp.merge(['one']),
                            notifications: InertiaProp.prepend(['new']),
                            settings: InertiaProp.deepMerge([theme: 'dark']),
                            profile: InertiaProp.once([name: 'Mattias'], 'profile', 123L)
                    ],
                    context
            )

        then:
            result.props.users == ['one']
            result.props.notifications == ['new']
            result.props.settings == [theme: 'dark']
            result.props.profile == [name: 'Mattias']
            result.mergeProps == ['users']
            result.prependProps == ['notifications']
            result.deepMergeProps == ['settings']
            result.onceProps == [profile: [prop: 'profile', expiresAt: 123L]]
    }

    def 'once props already loaded by the client are skipped'() {
        given:
            final context = new InertiaRequestContext(
                    exceptOnceProps: ['profile']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [profile: InertiaProp.once { throw new AssertionError((Object) 'must not evaluate') }],
                    context
            )

        then:
            result.props == [:]
            result.onceProps == [profile: [prop: 'profile', expiresAt: null]]
    }

    def 'nested props support dot notation in partial reloads'() {
        given:
            var evaluated = false
            final context = new InertiaRequestContext(
                    partialComponent: 'Dashboard',
                    partialData: ['auth.notifications']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Dashboard',
                    [auth: [
                            user: { evaluated = true; [name: 'Mattias'] },
                            notifications: ['Welcome']
                    ]],
                    context
            )

        then:
            result.props == [auth: [notifications: ['Welcome']]]
            !evaluated
    }

    def 'reset props are returned without merge metadata'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialData: ['users'],
                    reset: ['users']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [users: InertiaProp.merge(['fresh'])],
                    context
            )

        then:
            result.props == [users: ['fresh']]
            result.mergeProps.empty
    }

    def 'scroll props emit infinite-scroll metadata'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Posts/Index',
                    partialData: ['posts']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Posts/Index',
                    [posts: InertiaProp.scroll(
                            [data: ['first']],
                            'posts.data',
                            [pageName: 'page', currentPage: 1, nextPage: 2],
                            'id'
                    )],
                    context
            )

        then:
            result.props.posts == [data: ['first']]
            result.mergeProps == ['posts.data']
            result.matchPropsOn == ['posts.data.id']
            result.scrollProps == [posts: [pageName: 'page', currentPage: 1, nextPage: 2]]
    }

    def 'scroll props are merged where the client asks for with the merge intent #intent'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Posts/Index',
                    partialData: ['posts'],
                    infiniteScrollMergeIntent: intent
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Posts/Index',
                    [posts: InertiaProp.scroll(
                            [data: ['first']],
                            'posts.data',
                            [pageName: 'page', currentPage: 2, previousPage: 1, nextPage: 3],
                            'id'
                    )],
                    context
            )

        then:
            result.mergeProps == mergeProps
            result.prependProps == prependProps
            result.matchPropsOn == ['posts.data.id']

        where:
            intent    || mergeProps     | prependProps
            null      || ['posts.data'] | []
            'append'  || ['posts.data'] | []
            'prepend' || []             | ['posts.data']
    }

    def 'rescued deferred props are omitted and announced'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialData: ['permissions']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Users/Index',
                    [permissions: InertiaProp.deferred({
                        throw new IllegalStateException('unavailable')
                    }, 'default', true)],
                    context
            )

        then:
            result.props == [:]
            result.rescuedProps == ['permissions']
    }

    def 'reset scroll props include reset metadata without a merge instruction'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Posts/Index',
                    partialData: ['posts'],
                    reset: ['posts']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Posts/Index',
                    [posts: InertiaProp.scroll(
                            [data: ['fresh']],
                            'posts.data',
                            [pageName: 'page', currentPage: 1, nextPage: 2]
                    )],
                    context
            )

        then:
            result.props.posts == [data: ['fresh']]
            result.mergeProps.empty
            result.scrollProps == [posts: [pageName: 'page', currentPage: 1, nextPage: 2, reset: true]]
    }

    def 'merge variants emit matching paths when configured'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Feed',
                    partialData: ['posts', 'notifications', 'conversations']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Feed',
                    [
                            posts: InertiaProp.merge(['one'], 'id'),
                            notifications: InertiaProp.prepend(['new'], 'uuid'),
                            conversations: InertiaProp.deepMerge([data: []], 'id')
                    ],
                    context
            )

        then:
            result.mergeProps == ['posts']
            result.prependProps == ['notifications']
            result.deepMergeProps == ['conversations']
            result.matchPropsOn == ['posts.id', 'notifications.uuid', 'conversations.id']
    }

    def 'unrescued deferred prop failures are propagated'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Users/Index',
                    partialData: ['permissions']
            )

        when:
            InertiaPropResolver.resolve(
                    'Users/Index',
                    [permissions: InertiaProp.deferred({
                        throw new IllegalStateException('unavailable')
                    })],
                    context
            )

        then:
            thrown(IllegalStateException)
    }

    def 'nested described props are resolved on full visits'() {
        given:
            var evaluated = false

        when:
            final result = InertiaPropResolver.resolve(
                    'Dashboard',
                    [auth: [
                            user: { evaluated = true; [name: 'Mattias'] },
                            permissions: InertiaProp.deferred { ['read'] }
                    ]],
                    new InertiaRequestContext()
            )

        then:
            evaluated
            result.props.auth.user == [name: 'Mattias']
            result.props.auth.permissions == null
            result.deferredProps == [default: ['auth.permissions']]
    }

    def 'nested merge and once props retain their metadata paths'() {
        given:
            final context = new InertiaRequestContext(
                    partialComponent: 'Dashboard',
                    partialData: ['feed.items', 'auth.profile']
            )

        when:
            final result = InertiaPropResolver.resolve(
                    'Dashboard',
                    [
                            feed: [items: InertiaProp.merge(['one'])],
                            auth: [profile: InertiaProp.once([name: 'Mattias'])]
                    ],
                    context
            )

        then:
            result.props == [feed: [items: ['one']], auth: [profile: [name: 'Mattias']]]
            result.mergeProps == ['feed.items']
            result.onceProps == ['auth.profile': [prop: 'auth.profile', expiresAt: null]]
    }
}
