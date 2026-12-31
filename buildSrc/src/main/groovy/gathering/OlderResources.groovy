package gathering

import groovy.json.JsonGenerator
import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

/**
 * Writes the shared assets and data out again the way Minecraft 1.21.1 reads them.
 *
 * <p>Recipes, loot tables, advancements and a few models are written differently there and say the same thing, so
 * they are turned rather than kept twice: a recipe whose cost changes changes in both. A file 1.21.1 has one of
 * its own of is used instead, except the language file, whose own lines are added to the shared ones.
 */
@CacheableTask
abstract class OlderResources extends DefaultTask {

    @Internal
    abstract DirectoryProperty getShared()

    @Internal
    abstract DirectoryProperty getInstead()

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    ConfigurableFileCollection getSharedFiles() {
        project.files(shared.asFileTree)
    }

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    ConfigurableFileCollection getInsteadFiles() {
        project.files(instead.asFileTree)
    }

    @OutputDirectory
    abstract DirectoryProperty getInto()

    @Inject
    abstract FileSystemOperations getFiles()

    @TaskAction
    void write() {
        def own = instead.get().asFile
        def to = into.get().asFile
        files.delete { delete to }
        to.mkdirs()
        eachIn(shared.get().asFile) { String path, File file ->
            def mine = new File(own, path)
            if (path ==~ '.*/lang/[a-z_]+\\.json') {
                def words = readJson(file)
                if (mine.exists()) {
                    words.putAll(readJson(mine) as Map)
                }
                writeJson(new File(to, path), words)
            } else if (!mine.exists()) {
                def turned = path.endsWith('.json') ? older(path, file) : null
                turned == null ? copy(file, new File(to, path)) : writeJson(new File(to, path), turned)
            }
        }
        eachIn(own) { String path, File file ->
            if (!new File(to, path).exists()) {
                copy(file, new File(to, path))
            }
        }
    }

    /** The file as 1.21.1 has it, or null for one that is written the same in both. */
    static Object older(String path, File file) {
        if (path ==~ 'data/[^/]+/recipe/.*') {
            def recipe = readJson(file)
            if (recipe.key) {
                recipe.key = recipe.key.collectEntries { letter, what -> [letter, ingredient(what)] }
            }
            if (recipe.ingredients) {
                recipe.ingredients = recipe.ingredients.collect { ingredient(it) }
            }
            return recipe
        }
        if (path ==~ 'data/[^/]+/loot_table/.*') {
            return loot(readJson(file))
        }
        if (path ==~ 'data/[^/]+/advancement/.*') {
            def advancement = readJson(file)
            advancement.criteria?.each { name, criterion ->
                if (criterion.trigger == 'minecraft:recipe_unlocked') {
                    criterion.conditions = [recipe: criterion.conditions.recipes]
                }
            }
            def background = advancement.display?.background
            if (background) {
                def cut = background.indexOf(':')
                advancement.display.background =
                        "${background.substring(0, cut)}:textures/${background.substring(cut + 1)}.png".toString()
            }
            return advancement
        }
        // Minecraft works out for itself now that a model has holes in it. It was told, then.
        if (path ==~ 'assets/[^/]+/models/block/.*display_case.*') {
            return [render_type: 'minecraft:cutout'] + readJson(file)
        }
        return null
    }

    static Object ingredient(Object what) {
        if (what instanceof List) {
            return what.collect { ingredient(it) }
        }
        what.startsWith('#') ? [tag: what.substring(1)] : [item: what]
    }

    /** One condition and one change to what drops were each a list, and each was named by what it was. */
    static Object loot(Object said) {
        if (said instanceof List) {
            return said.collect { loot(it) }
        }
        if (!(said instanceof Map)) {
            return said
        }
        def out = new LinkedHashMap()
        said.each { key, value ->
            if (key == 'condition' && !(value instanceof String)) {
                out.conditions = listed(value, 'condition')
            } else if (key == 'modifier' && !(value instanceof String)) {
                out.functions = listed(value, 'function')
            } else {
                out[key] = loot(value)
            }
        }
        return out
    }

    static List listed(Object value, String kind) {
        (value instanceof List ? value : [value]).collect { one ->
            def rest = new LinkedHashMap(loot(one) as Map)
            def type = rest.remove('type')
            [(kind): type] + rest
        }
    }

    static void eachIn(File root, Closure what) {
        if (!root.exists()) {
            return
        }
        def from = root.toPath()
        root.eachFileRecurse(groovy.io.FileType.FILES) { file ->
            what(from.relativize(file.toPath()).toString().replace('\\', '/'), file)
        }
    }

    static Object readJson(File file) {
        new JsonSlurper().parse(file, 'UTF-8')
    }

    static void writeJson(File file, Object json) {
        file.parentFile.mkdirs()
        def plain = new JsonGenerator.Options().disableUnicodeEscaping().build()
        file.setText(JsonOutput.prettyPrint(plain.toJson(json), true) + '\n', 'UTF-8')
    }

    static void copy(File file, File to) {
        to.parentFile.mkdirs()
        Files.copy(file.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
