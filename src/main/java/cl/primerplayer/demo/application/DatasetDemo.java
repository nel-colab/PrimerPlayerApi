package cl.primerplayer.demo.application;

import java.util.regex.Pattern;

/**
 * Adapta {@code scripts/db/02-poblar-base.sql} (pensado para psql) para ejecutarlo desde la aplicación con JDBC:
 * quita los comandos de psql ({@code \if}, {@code \set}, {@code \gset}), fija la escala en 1, elimina el bloque de
 * contraseña propia (la contraseña de la demo la pone la app) y la restricción por nombre de base (la demo puede
 * llamarse como quiera; la protección aquí es {@code pp.demo.activo} y que la base esté vacía).
 */
final class DatasetDemo {

    private static final Pattern GUARDA_NOMBRE_BASE = Pattern.compile(
            "IF current_database\\(\\) NOT IN \\([^)]*\\) THEN.*?END IF;", Pattern.DOTALL);

    private DatasetDemo() {
    }

    static String paraJdbc(String script) {
        String sql = script.replace("\r\n", "\n");
        int bloqueClave = sql.indexOf("\\if :{?clave}");
        int commit = sql.lastIndexOf("\nCOMMIT;");
        if (bloqueClave >= 0 && commit > bloqueClave) {
            sql = sql.substring(0, bloqueClave) + sql.substring(commit + 1);
        }
        sql = GUARDA_NOMBRE_BASE.matcher(sql).replaceAll("");
        sql = sql.replace(":'escala'", "'1'");
        StringBuilder salida = new StringBuilder(sql.length());
        for (String linea : sql.split("\n", -1)) {
            if (!linea.stripLeading().startsWith("\\")) {
                salida.append(linea).append('\n');
            }
        }
        return salida.toString();
    }
}
