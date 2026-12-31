package gathering

import java.util.regex.Pattern
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import javax.inject.Inject

/**
 * Writes the shared Java out again with an older Minecraft's names in it.
 *
 * <p>Line for line, so a compiler error or a stack trace in the older version points at the same line of the
 * file somebody would go and edit. A file the older version has one of its own of is left out, and so is one
 * its list says it does without.
 */
@CacheableTask
abstract class OlderJava extends DefaultTask {

    /** The shared source, by folder. */
    @Internal
    abstract DirectoryProperty getShared()

    /** What the older version has instead, under the same paths. */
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

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    abstract RegularFileProperty getNames()

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    abstract RegularFileProperty getWithout()

    @OutputDirectory
    abstract DirectoryProperty getInto()

    @Inject
    abstract FileSystemOperations getFiles()

    @TaskAction
    void write() {
        def rules = OlderJava.rulesIn(names.get().asFile)
        def left = OlderJava.linesIn(without.get().asFile) as Set
        def from = shared.get().asFile.toPath()
        def own = instead.get().asFile
        def to = into.get().asFile
        files.delete { delete to }
        to.mkdirs()
        shared.asFileTree.matching { include '**/*.java' }.each { file ->
            def path = from.relativize(file.toPath()).toString().replace('\\', '/')
            if (path in left || new File(own, path).exists()) {
                return
            }
            def text = file.getText('UTF-8')
            rules.each { rule ->
                if (rule.only.empty || rule.only.any { ('/' + path).contains(it) }) {
                    text = rule.pattern.matcher(text).replaceAll(rule.old)
                }
            }
            def written = new File(to, path)
            written.parentFile.mkdirs()
            written.setText(text, 'UTF-8')
        }
    }

    static List<String> linesIn(File file) {
        file.readLines('UTF-8').findAll { !it.isBlank() && !it.startsWith('#') }
    }

    /**
     * What stands for an argument in a line of the list: {this}, which is anything in one piece, and {this...},
     * which is everything as far as what the line has next.
     */
    private static final Pattern HOLE = Pattern.compile('\\{(\\w+)(\\.\\.\\.)?}')

    /**
     * The rules in the list, in its order. One that ends at its arrow takes the newer name out, and those under
     * a heading in [brackets] keep to files with one of the names there in their path.
     */
    static List<Map> rulesIn(File file) {
        def rules = []
        def only = []
        linesIn(file).each { line ->
            if (line.startsWith('[')) {
                only = line == '[everywhere]' ? [] : line.replaceAll('^\\[|]$', '').split(' ') as List
                return
            }
            def cut = line.indexOf(' ->')
            if (cut < 1 || !(line.length() == cut + 3 || line.charAt(cut + 3) == (char) ' ')) {
                throw new GradleException("${file}: not \"newer name -> older name\": ${line}")
            }
            def newer = line.substring(0, cut)
            def older = line.length() == cut + 3 ? '' : line.substring(cut + 4)
            def start = Character.isJavaIdentifierPart(newer.charAt(0)) ? '(?<![\\w$])' : ''
            def end = Character.isJavaIdentifierPart(newer.charAt(newer.length() - 1)) ? '(?![\\w$])' : ''
            rules << [only: only, pattern: Pattern.compile(start + around(newer, { Pattern.quote(it) }, { name, rest -> "(?<${name}>${rest ? '[^;]+?' : '[^\\s(),;]+'})" }) + end),
                      old: around(older, { java.util.regex.Matcher.quoteReplacement(it) }, { name, rest -> "\${${name}}" })]
        }
        return rules
    }

    /** The line with one thing done to what is written out and another to what is left open. */
    static String around(String line, Closure<String> written, Closure<String> open) {
        def out = new StringBuilder()
        def at = 0
        def hole = HOLE.matcher(line)
        while (hole.find()) {
            out << written(line.substring(at, hole.start())) << open(hole.group(1), hole.group(2) != null)
            at = hole.end()
        }
        out << written(line.substring(at))
        return out.toString()
    }
}
