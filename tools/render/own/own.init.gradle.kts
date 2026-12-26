/** Photographs the screens of this app itself, without a device. See ../README.md. Nothing of it reaches an APK. */
val here = File(System.getProperty("render.own") ?: error("Pass -Drender.own=<this folder>"))

gradle.beforeProject {
    if (path != ":app") return@beforeProject
    val project = this
    val sandbox = configurations.create("renderSandbox") { isTransitive = false }
    val files = tasks.register("renderSandboxFiles", Sync::class.java) { from(sandbox); into(layout.buildDirectory.dir("robolectric")) }
    afterEvaluate {
        tasks.withType(Test::class.java).configureEach {
            dependsOn(files); outputs.upToDateWhen { false }; maxHeapSize = "2g"
            systemProperty("render.out", rootProject.file("build/render").path)
            systemProperty("robolectric.offline", "true")
            systemProperty("robolectric.dependency.dir", project.layout.buildDirectory.dir("robolectric").get().asFile.path)
        }
    }
    apply(mapOf("from" to "$here/own.gradle"))
}
