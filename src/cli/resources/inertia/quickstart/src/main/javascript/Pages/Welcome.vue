<script setup>
import { computed } from 'vue'
import { Deferred, Head, router, useForm, usePage } from '@inertiajs/vue3'
import { WelcomeController } from '@/routes'

const props = defineProps({ appName: String, tasks: Array, server: Object })

const page = usePage()
const remaining = computed(() => props.tasks.filter(task => !task.done).length)

// Only the props that change are sent back
const options = { only: ['tasks', 'errors'], preserveScroll: true }

const form = useForm({ title: '' })
const add = () => form.submit(WelcomeController.save(), { ...options, onSuccess: () => form.reset() })
const toggle = task => router.visit(WelcomeController.toggle(task.id), options)
const remove = task => router.visit(WelcomeController.delete(task.id), options)
const refresh = () => router.reload({ only: ['server'] })
</script>

<template>
  <Head title="Welcome" />
  <main class="welcome">
    <header>
      <h1>{{ appName }} is running</h1>
      <p>
        This page is a Vue component with props from a Grails controller.
        Everything you do here is handled by <code>WelcomeController</code>, without a page load.
      </p>
    </header>

    <section class="panel tasks">
      <div class="panel-title">
        <h2>Tasks</h2>
        <span>{{ remaining }} left</span>
      </div>

      <form @submit.prevent="add">
        <label for="title">New task</label>
        <div class="field">
          <input id="title" v-model="form.title" autocomplete="off" :aria-invalid="!!form.errors.title" aria-describedby="title-message">
          <button type="submit" class="primary" :disabled="form.processing">Add task</button>
        </div>
        <p id="title-message" class="message" :class="{ error: form.errors.title }" role="status">
          {{ form.errors.title ?? page.flash.success }}
        </p>
      </form>

      <ul v-if="tasks.length">
        <li v-for="task in tasks" :key="task.id" :class="{ done: task.done }">
          <label>
            <input type="checkbox" :checked="task.done" @change="toggle(task)">
            <span>{{ task.title }}</span>
          </label>
          <button type="button" class="quiet" :aria-label="`Delete ${task.title}`" @click="remove(task)">Delete</button>
        </li>
      </ul>
      <p v-else class="message">No tasks left. Add one above.</p>
    </section>

    <aside class="panel server">
      <div class="panel-title">
        <h2>Server</h2>
        <button type="button" class="quiet" @click="refresh">Refresh</button>
      </div>
      <Deferred data="server">
        <template #fallback>
          <p class="message">Loading&hellip;</p>
        </template>
        <dl>
          <template v-for="(value, name) in server" :key="name">
            <dt>{{ name }}</dt>
            <dd>{{ value }}</dd>
          </template>
        </dl>
      </Deferred>
    </aside>

    <footer>
      <a href="https://matrei.github.io/grails-inertia-plugin/">Plugin documentation</a>
      <a href="https://inertiajs.com/docs">Inertia.js</a>
      <a href="https://vuejs.org/guide/">Vue</a>
    </footer>
  </main>
</template>
