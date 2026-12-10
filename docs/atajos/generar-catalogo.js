// Genera ios-shared/src/commonMain/kotlin/com/allthis/ios/data/AutomationCatalogJson.kt a partir de docs/atajos/catalogo-atajos.json.
// Uso (desde la raíz del repositorio): node docs/atajos/generar-catalogo.js
// El JSON va troceado en literales de menos de 20 000 caracteres: la JVM no admite constantes de texto de más de 65 535 bytes.
// La prueba CentroAutomatizacionesTest.elCatalogoEmpaquetadoEsElDeDocs comprueba que el .kt coincide con el JSON.
const fs = require("fs")
const path = require("path")
const root = path.resolve(__dirname, "..", "..")
const src = path.join(root, "docs", "atajos", "catalogo-atajos.json")
const out = path.join(root, "ios-shared", "src", "commonMain", "kotlin", "com", "allthis", "ios", "data", "AutomationCatalogJson.kt")
const text = fs.readFileSync(src, "utf8")
JSON.parse(text) // Falla aquí si el JSON está roto.
const parts = []
for (let i = 0; i < text.length; i += 15000) parts.push(text.slice(i, i + 15000))
const lit = (s) => JSON.stringify(s).replace(/\$/g, "\\$")
const body = [
  "package com.allthis.ios.data",
  "",
  "// Archivo generado por docs/atajos/generar-catalogo.js a partir de docs/atajos/catalogo-atajos.json. No editar a mano.",
  "",
  "/** Catálogo curado del Centro de automatizaciones (JSON tal cual), empaquetado en la app para funcionar sin conexión. */",
  "internal object AutomationCatalogJson {",
  "    internal val text: String by lazy { parts.joinToString(\"\") }",
  "    private val parts: List<String> get() = listOf(",
  ...parts.map((p) => "        " + lit(p) + ","),
  "    )",
  "}",
  "",
].join("\n")
fs.writeFileSync(out, body)
console.log("Escrito " + out + " (" + parts.length + " trozos)")
