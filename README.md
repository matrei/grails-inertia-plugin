# 🧩 Grails Adapter for Inertia.js

[![Maven Central](https://img.shields.io/maven-central/v/io.github.matrei/grails-inertia.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/io.github.matrei/grails-inertia) [![Java CI](https://github.com/matrei/grails-inertia-plugin/actions/workflows/gradle-check.yml/badge.svg?event=push)](https://github.com/matrei/grails-inertia-plugin/actions/workflows/gradle-check.yml)

Grails plugin for using [Inertia.js](https://inertiajs.com/) to build single-page apps without building an API.

## ❔ What is Inertia.js?

Inertia.js lets you, in its own words, *“quickly build modern single-page React, Vue and Svelte apps using classic server-side routing and controllers”.*

Using Inertia.js allows using your favorite MVC server-side framework (Grails obviously) with your favorite client-side SPA framework - no need to build a separate API.

## 🎬 Demo application

***Ping CRM*** is an application using this plugin\
**[Source](https://github.com/matrei/pingcrm-grails) | [Live Demo](https://pingcrm.matrei.dev)**

>[!NOTE]
>This is a port to Grails/Groovy of the original [Ping CRM demo](https://github.com/inertiajs/pingcrm) written in Laravel/PHP. 

![Screenshot of the Ping CRM application](screenshot.png)

## 📖 Documentation

* [Reference documentation](https://matrei.github.io/grails-inertia-plugin/latest/) of the latest release
* [Reference documentation](https://matrei.github.io/grails-inertia-plugin/snapshot/) of the next version, in development

## 📦 Installation

Add the plugin to the dependencies in `build.gradle`:
```groovy
implementation 'io.github.matrei:grails-inertia:4.2.0'
```

Then set up the client with Vue 3 and Vite, and an example page:
```shell
./gradlew inertiaQuickstart
npm install
```

See [Quickstart](https://matrei.github.io/grails-inertia-plugin/latest/#quickstart) in the documentation for how to run it, or
[set up the client by hand](https://matrei.github.io/grails-inertia-plugin/latest/#client).

> [!NOTE]
> For Grails 8/Java 21 - use the latest version of the plugin.\
> For Grails 7/Java 17 - use version 3.\
> For Grails 6/Java 11 - use version 2 (io.github.matrei:grails-inertia-plugin).\
> For Grails 5/Java 8 - use version 1 (io.github.matrei:grails-inertia-plugin).

## 🚀 Usage

Select which JavaScript page component to render in your Grails controllers, and pass its props to it:
```groovy
// grails-app/controllers/myapp/BookController.groovy
class BookController {

    def index() {
        final books = ['Grails in Action', 'Programming Grails', 'The Definitive Guide to Grails 2']
        renderInertia('Books/Index', [books: books])
    }
}
```
```vue
<!-- src/main/javascript/Pages/Books/Index.vue -->
<script setup>
defineProps({ books: Array })
</script>
<template>
  <ul>
    <li v-for="book in books">{{ book }}</li>
  </ul>
</template>
```

## 🐞 Issues and Contributions

Report bugs and ask for features in the [issue tracker](https://github.com/matrei/grails-inertia-plugin/issues).
Contributions are welcome as pull requests.

The reference documentation is written in AsciiDoc in [`docs/src/docs`](docs/src/docs). Generate it, together with the
API documentation, into `build/site` with:
```shell
./gradlew docs
```
