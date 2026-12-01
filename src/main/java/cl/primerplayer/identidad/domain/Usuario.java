package cl.primerplayer.identidad.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import cl.primerplayer.shared.api.Rol;

/** Agregado Usuario. Modelo puro: sin anotaciones de JPA ni de Spring. */
public final class Usuario {

    private final Long id;
    private final String email;
    private final String nombre;
    private final String telefono;
    private final String rut;
    private final String passwordHash;
    private final Set<Rol> roles;
    private final boolean activo;
    private final boolean anonimo;
    private final Instant emailVerificadoEn;
    private final int intentosFallidos;
    private final Instant bloqueadoHasta;
    private final Instant creadoEn;
    private final Instant eliminadoEn;

    private Usuario(Long id, String email, String nombre, String telefono, String rut, String passwordHash, Set<Rol> roles,
                    boolean activo, boolean anonimo, Instant emailVerificadoEn, int intentosFallidos, Instant bloqueadoHasta,
                    Instant creadoEn, Instant eliminadoEn) {
        this.id = id;
        this.email = Objects.requireNonNull(email);
        this.nombre = Objects.requireNonNull(nombre);
        this.telefono = telefono;
        this.rut = rut;
        this.passwordHash = passwordHash;
        this.roles = Rol.normalizar(Objects.requireNonNull(roles));
        this.activo = activo;
        this.anonimo = anonimo;
        this.emailVerificadoEn = emailVerificadoEn;
        this.intentosFallidos = intentosFallidos;
        this.bloqueadoHasta = bloqueadoHasta;
        this.creadoEn = Objects.requireNonNull(creadoEn);
        this.eliminadoEn = eliminadoEn;
    }

    /** Registro público: siempre CLIENTE, activo y con el correo sin verificar. */
    public static Usuario registrarCliente(String nombre, String email, String passwordHash, Instant ahora) {
        return new Usuario(null, normalizarEmail(email), nombre.strip(), null, null, Objects.requireNonNull(passwordHash),
                Set.of(Rol.CLIENTE), true, false, null, 0, null, ahora, null);
    }

    /** Cuenta creada al entrar con Google: CLIENTE, sin contraseña y con el correo verificado por Google. */
    public static Usuario registrarConGoogle(String nombre, String email, Instant ahora) {
        String n = nombre == null || nombre.isBlank() ? email.substring(0, email.indexOf('@')) : nombre.strip();
        return new Usuario(null, normalizarEmail(email), n.length() > 120 ? n.substring(0, 120) : n, null, null, null,
                Set.of(Rol.CLIENTE), true, false, ahora, 0, null, ahora, null);
    }

    /** Usuario creado por la tienda (o la semilla de desarrollo): rol a elección y correo ya verificado. */
    public static Usuario crearVerificado(String nombre, String email, String passwordHash, Rol rol, Instant ahora) {
        return new Usuario(null, normalizarEmail(email), nombre.strip(), null, null, Objects.requireNonNull(passwordHash),
                Set.of(rol), true, false, ahora, 0, null, ahora, null);
    }

    public static Usuario reconstituir(Long id, String email, String nombre, String passwordHash, Rol rol,
                                       boolean activo, boolean anonimo, Instant emailVerificadoEn,
                                       int intentosFallidos, Instant bloqueadoHasta, Instant creadoEn,
                                       Instant eliminadoEn) {
        return reconstituir(id, email, nombre, null, null, passwordHash, rol, activo, anonimo, emailVerificadoEn,
                intentosFallidos, bloqueadoHasta, creadoEn, eliminadoEn);
    }

    public static Usuario reconstituir(Long id, String email, String nombre, String telefono, String rut,
                                       String passwordHash, Rol rol, boolean activo, boolean anonimo,
                                       Instant emailVerificadoEn, int intentosFallidos, Instant bloqueadoHasta,
                                       Instant creadoEn, Instant eliminadoEn) {
        return reconstituir(id, email, nombre, telefono, rut, passwordHash, Set.of(rol), activo, anonimo,
                emailVerificadoEn, intentosFallidos, bloqueadoHasta, creadoEn, eliminadoEn);
    }

    public static Usuario reconstituir(Long id, String email, String nombre, String telefono, String rut,
                                       String passwordHash, Set<Rol> roles, boolean activo, boolean anonimo,
                                       Instant emailVerificadoEn, int intentosFallidos, Instant bloqueadoHasta,
                                       Instant creadoEn, Instant eliminadoEn) {
        return new Usuario(id, email, nombre, telefono, rut, passwordHash, roles, activo, anonimo, emailVerificadoEn,
                intentosFallidos, bloqueadoHasta, creadoEn, eliminadoEn);
    }

    public static String normalizarEmail(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    /**
     * El cliente anónimo de mostrador, los inactivos y los eliminados nunca inician sesión. Una cuenta sin contraseña
     * (creada con Google) sí puede: entra con Google, y con contraseña solo después de definirla.
     */
    public boolean puedeIniciarSesion() {
        return activo && !anonimo && eliminadoEn == null;
    }

    public boolean tienePassword() {
        return passwordHash != null;
    }

    /** Para comprar en la web: cuenta activa, no eliminada, no anónima y con el correo verificado. */
    public boolean puedeComprar() {
        return activo && !anonimo && eliminadoEn == null && emailVerificadoEn != null;
    }

    public boolean estaBloqueado(Instant ahora) {
        return bloqueadoHasta != null && bloqueadoHasta.isAfter(ahora);
    }

    public Long id() { return id; }
    public String email() { return email; }
    public String nombre() { return nombre; }
    public String telefono() { return telefono; }
    public String rut() { return rut; }
    public String passwordHash() { return passwordHash; }
    /** Rol principal (el de mayor jerarquía). */
    public Rol rol() { return Rol.principal(roles); }
    public Set<Rol> roles() { return roles; }
    public boolean activo() { return activo; }
    public boolean anonimo() { return anonimo; }
    public Instant emailVerificadoEn() { return emailVerificadoEn; }
    public int intentosFallidos() { return intentosFallidos; }
    public Instant bloqueadoHasta() { return bloqueadoHasta; }
    public Instant creadoEn() { return creadoEn; }
    public Instant eliminadoEn() { return eliminadoEn; }

    @Override
    public String toString() {   // sin hash de contraseña
        return "Usuario[id=" + id + ", email=" + email + ", roles=" + roles + "]";
    }
}
