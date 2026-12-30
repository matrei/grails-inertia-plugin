package @app.package@

import java.time.LocalTime
import java.time.temporal.ChronoUnit

import grails.plugin.inertia.Inertia
import grails.util.GrailsUtil
import grails.validation.Validateable

/**
 * An example of a page with Inertia. The tasks are kept in the session, so it doesn't need a database.
 */
class WelcomeController {

    static allowedMethods = [save: 'POST', toggle: 'PUT', delete: 'DELETE']

    def index() {
        renderInertia('Welcome', [
                appName: grailsApplication.metadata.applicationName,
                tasks: tasks,
                // Not part of the first response: the page asks for it when it's shown
                server: Inertia.defer { serverInfo() }
        ])
    }

    def save(TaskCommand command) {
        if (command.hasErrors()) {
            final error = message(code: 'task.title.invalid', default: 'Write a task of 1 to 80 characters.')
            chain(action: 'index', model: [errors: [title: error]])
            return
        }
        tasks = tasks + [[id: UUID.randomUUID().toString(), title: command.title, done: false]]
        flash.success = 'The task is added'
        redirect(action: 'index')
    }

    def toggle(String id) {
        tasks = tasks.collect { it.id == id ? it + [done: !it.done] : it }
        redirect(action: 'index')
    }

    def delete(String id) {
        tasks = tasks.findAll { it.id != id }
        flash.success = 'The task is deleted'
        redirect(action: 'index')
    }

    private List<Map> getTasks() {
        // Not ?: since the list is empty when all tasks are deleted
        session.tasks != null ? session.tasks : [
                [id: '1', title: 'Change this page in src/main/javascript/Pages/Welcome.vue', done: false],
                [id: '2', title: 'Add a page of your own, and show it with renderInertia()', done: false],
                [id: '3', title: 'Run ./gradlew inertiaQuickstart', done: true]
        ]
    }

    private void setTasks(List<Map> tasks) {
        session.tasks = tasks
    }

    private static Map serverInfo() {
        final runtime = Runtime.runtime
        [
                grails: GrailsUtil.grailsVersion,
                groovy: GroovySystem.version,
                java: System.getProperty('java.version'),
                memory: "${(runtime.totalMemory() - runtime.freeMemory()).intdiv(1024 * 1024)} MB".toString(),
                time: LocalTime.now().truncatedTo(ChronoUnit.SECONDS).toString()
        ]
    }
}

class TaskCommand implements Validateable {

    String title

    static constraints = {
        title(nullable: false, blank: false, maxSize: 80)
    }
}
