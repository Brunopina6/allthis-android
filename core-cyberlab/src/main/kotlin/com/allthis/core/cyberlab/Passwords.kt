package com.allthis.core.cyberlab

import java.security.SecureRandom
import kotlin.math.ln

enum class CharClass(val label: String, val chars: String) {
    LOWER("minúsculas", "abcdefghijkmnopqrstuvwxyz"),
    UPPER("mayúsculas", "ABCDEFGHJKLMNPQRSTUVWXYZ"),
    DIGITS("números", "23456789"),
    SYMBOLS("símbolos", "!#$%&*+-=?@_.:;~^"),
}

/** Lo mismo con todos los caracteres (incluidos los que se confunden: l, I, O, 0, 1). */
private val FULL = mapOf(
    CharClass.LOWER to "abcdefghijklmnopqrstuvwxyz",
    CharClass.UPPER to "ABCDEFGHIJKLMNOPQRSTUVWXYZ",
    CharClass.DIGITS to "0123456789",
    CharClass.SYMBOLS to "!#$%&*+-=?@_.:;~^",
)

data class Generated(val value: String, val entropyBits: Double) {
    override fun toString() = "Generated(len=${value.length}, bits=${"%.0f".format(entropyBits)})"
}

enum class Strength(val label: String) { VERY_WEAK("Muy débil"), WEAK("Débil"), FAIR("Aceptable"), STRONG("Fuerte"), VERY_STRONG("Muy fuerte") }

/** Generador con [SecureRandom]. Nada se guarda ni se registra. */
class PasswordGenerator(private val random: SecureRandom = SecureRandom()) {
    /**
     * Contraseña de [length] caracteres (8–128) con al menos uno de cada clase elegida. [avoidAmbiguous] quita
     * l/I/O/0/1. La entropía es la del espacio de búsqueda: length · log2(tamaño del alfabeto).
     */
    fun password(length: Int, classes: Set<CharClass>, avoidAmbiguous: Boolean = true): Generated {
        require(length in 8..128) { "Longitud entre 8 y 128" }
        require(classes.isNotEmpty())
        val sets = classes.sortedBy { it.ordinal }.map { if (avoidAmbiguous) it.chars else FULL.getValue(it) }
        val alphabet = sets.joinToString("")
        val out = CharArray(length)
        // Uno de cada clase y el resto del alfabeto completo; luego se baraja (Fisher-Yates).
        sets.forEachIndexed { i, s -> out[i] = s[random.nextInt(s.length)] }
        for (i in sets.size until length) out[i] = alphabet[random.nextInt(alphabet.length)]
        for (i in length - 1 downTo 1) { val j = random.nextInt(i + 1); val t = out[i]; out[i] = out[j]; out[j] = t }
        return Generated(String(out), length * log2(alphabet.length.toDouble()))
    }

    /** Frase de [words] palabras (3–12) de la lista española propia; [addNumber] añade un número de 2 cifras. */
    fun passphrase(words: Int, separator: String = "-", capitalize: Boolean = false, addNumber: Boolean = false): Generated {
        require(words in 3..12)
        val list = SpanishWords.list
        val chosen = (1..words).map { list[random.nextInt(list.size)] }.map { if (capitalize) it.replaceFirstChar(Char::uppercaseChar) else it }
        var bits = words * log2(list.size.toDouble())
        var value = chosen.joinToString(separator)
        if (addNumber) { value += separator + (10 + random.nextInt(90)); bits += log2(90.0) }
        return Generated(value, bits)
    }

    companion object {
        fun log2(x: Double) = ln(x) / ln(2.0)

        /**
         * Estimación prudente para una contraseña escrita por el usuario: alfabeto por las clases que usa, penalizando
         * repeticiones y secuencias. Es orientativa: una contraseña «personal» puede ser más débil de lo que parece.
         */
        fun estimate(pw: String): Double {
            if (pw.isEmpty()) return 0.0
            var pool = 0
            if (pw.any { it in 'a'..'z' }) pool += 26
            if (pw.any { it in 'A'..'Z' }) pool += 26
            if (pw.any { it.isDigit() }) pool += 10
            if (pw.any { !it.isLetterOrDigit() && it.code < 128 }) pool += 33
            if (pw.any { it.code >= 128 }) pool += 64
            // Caracteres «efectivos»: los repetidos seguidos o en secuencia (abc, 123) cuentan la mitad.
            var effective = 0.0
            for (i in pw.indices) {
                val prev = pw.getOrNull(i - 1)
                effective += if (prev != null && (prev == pw[i] || pw[i].code - prev.code == 1 || prev.code - pw[i].code == 1)) 0.5 else 1.0
            }
            val lower = pw.lowercase()
            if (COMMON.any { it in lower }) effective = minOf(effective, 4.0)
            return effective * log2(pool.toDouble())
        }

        fun strength(bits: Double) = when {
            bits < 28 -> Strength.VERY_WEAK
            bits < 45 -> Strength.WEAK
            bits < 60 -> Strength.FAIR
            bits < 80 -> Strength.STRONG
            else -> Strength.VERY_STRONG
        }

        private val COMMON = listOf("password", "contrasena", "contraseña", "123456", "qwerty", "admin", "iloveyou", "abc123", "111111", "000000", "letmein", "hola", "españa", "madrid", "barcelona")
    }
}

/** Lista propia de palabras españolas comunes (unas 500), sin tildes ni «ñ» para escribirlas en cualquier teclado. */
object SpanishWords {
    val list: List<String> = """
        abeja abrigo aceite acero agua aguila ahora aire ajo alba alegre alma almendra altar alto amigo ancla angel anillo animal
        antena arbol arco arena arroz arte asiento astro atlas aula avena avion ayer azul bahia baile balcon ballena banco bandera
        barco barro baston baul beso biblioteca bicicleta blanco bloque boca bolsa bombilla bosque bota botella brazo brisa broma
        bruja buho burbuja caballo cabra cacao cadena cafe caja calle calma cama camino campana campo canal cancion canela cangrejo
        canoa cantera capa carbon carta casa castillo cebolla cedro cereza cesta cielo cierto cine circo ciudad clavo coche cocina
        codo cohete cola colina collar color cometa concha conejo copa coral corazon cordero corona costa cristal cuaderno
        cuadro cubo cuchara cuello cuerda cueva cumbre cuna dado dardo dedo delfin desierto diamante diente disco domingo dragon
        ducha duna eco edificio elefante enero escalera escoba espejo espiga estrella estufa faro fiesta flecha flor foca fresa
        fruta fuego fuente galleta gallina ganso garaje gato gigante girasol globo gorra gota grano granja grillo guante guitarra
        gusano hada harina helado helecho hielo hierba higo hilo hoja hormiga horno hotel hueso huevo humo iglesia imagen isla
        jabon jardin jarra jirafa joya juego jueves jugo junco lago lagarto lana lapiz largo lata laurel leche lechuza lente
        leon libro lima limon linterna llama llave lluvia lobo loro luna lunes madera maleta mango manta manzana mapa mar
        marco mariposa martes mesa miel mina mirlo mochila molino moneda mono montana mora mosca motor muela muelle mundo
        museo nabo naranja nariz nave nido niebla nieve noche norte nube nuez oasis ola olivo olla onda oreja oro oso
        otono oveja pajaro pala paloma pan panda papel parque pasto patio pato pavo payaso pecera peine pelota pera perla perro
        pez piano pico piedra pimienta pino pinza pipa piscina planeta plato playa pluma polen pollo poncho puente puerta pulpo
        queso rama rana raton rayo red regalo reloj remo rio roble roca rosa rubi rueda sabado sal salmon salto sandia sapo
        selva semilla senda serpiente seta silla sirena sol sombra sombrero sopa sotano suelo sueno taburete tambor taza teatro
        tejado tela tenedor tierra tigre tijera tinta toalla tomate tormenta toro torre tortuga trigo trueno tulipan tunel uva
        vaca valle vapor vaso vela venado ventana verano viento viernes vino violin volcan yate yegua yogur zanahoria zapato zorro
        abanico acordeon aguja albahaca alfombra almohada alpaca ambar ancho apio arandano ardilla arpa avellana azafran bambu
        bananero barca batido bellota berenjena bisonte bizcocho bufanda buzon cactus calabaza calcetin camello canario
        candado canguro capitan caracol carrete cartero castor cebra cenit cerezo chaleco chispa chocolate ciervo cigarra cisne
        clavel cobre cojin colibri comedor cometin compas cordillera cosecha cuarzo cupula delantal diadema dinosaurio duende
        enebro erizo escarcha esfera esmeralda espinaca establo faisan farol flamenco fogata frambuesa gacela gaviota geranio
        golondrina gorrion granada hamaca hiedra hipopotamo hongo jaguar jazmin koala lagartija lavanda lenteja libelula lince
        lirio luciernaga madrono magnolia mandarina mapache mariquita medusa melocoton menta mercurio meteoro mimosa mirador
        molusco murcielago naranjo narciso nectar nenufar nogal nutria ocaso orquidea ostra pantera papaya pegaso pelicano
        pepino perdiz petalo pinguino pistacho platano pomelo puma quetzal rabano rocio romero ruisenor salamandra sauce
        sardina tejon tiburon tomillo topacio trebol trucha turquesa vainilla velero violeta zafiro zarza zinc
    """.trim().split(Regex("\\s+")).map { it.trimEnd('_') }.distinct().filter { it.all { c -> c in 'a'..'z' } }.take(512)
}
