package myobjects.classcreator;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import javax.lang.model.SourceVersion;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Génère les classes de tables avec le compilateur du JDK courant. */
public class ClassCreator {
    public static void validateIdentifier(String value) {
        if (value == null || !value.matches("[A-Za-z][A-Za-z0-9_]*")
                || !SourceVersion.isIdentifier(value) || SourceVersion.isKeyword(value)) {
            throw new IllegalArgumentException("Identifiant Java invalide : " + value);
        }
    }

    public void createClass(String pack, String nom, String[] types, String[] names) throws Exception {
        validateIdentifier(pack);
        validateIdentifier(nom);
        if (types.length == 0 || types.length != names.length)
            throw new IllegalArgumentException("Colonnes invalides");
        Set<String> unique = new HashSet<String>();
        StringBuilder source = new StringBuilder("package " + pack
                + ";\nimport myobjects.inserable.Inserable;\nimport java.util.Date;\npublic class "
                + nom + " extends Inserable {\n");
        for (int i = 0; i < types.length; i++) {
            validateIdentifier(names[i]);
            if (!Arrays.asList("String", "int", "double", "Date").contains(types[i])
                    || !unique.add(names[i]) || names[i].equals("class") || names[i].equals("inserer"))
                throw new IllegalArgumentException("Colonne invalide : " + names[i]);
            String suffix = Character.toUpperCase(names[i].charAt(0)) + names[i].substring(1);
            source.append(types[i]).append(' ').append(names[i]).append(";\n")
                  .append("public void set").append(suffix).append('(').append(types[i])
                  .append(" value) { this.").append(names[i]).append(" = value; }\n")
                  .append("public ").append(types[i]).append(" get").append(suffix)
                  .append("() { return this.").append(names[i]).append("; }\n");
        }
        source.append("}\n");
        Path temporary = Files.createTempDirectory("harenasql-table-");
        Path file = temporary.resolve(nom + ".java");
        try {
            Files.write(file, source.toString().getBytes(StandardCharsets.UTF_8));
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) throw new IllegalStateException("Un JDK est nécessaire");
            int status = compiler.run(null, null, null, "-encoding", "UTF-8", "-classpath",
                    System.getProperty("java.class.path"), "-d", Paths.get(".").toAbsolutePath().toString(),
                    file.toString());
            if (status != 0) throw new IllegalStateException("Compilation de la table échouée");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(temporary);
        }
    }
}
