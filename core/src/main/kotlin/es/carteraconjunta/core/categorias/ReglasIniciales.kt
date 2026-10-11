package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.ReglaCategoria

/**
 * Palabras clave con las que empieza `category_rules` (tabla de *Categorías* en docs/PLAN.md).
 *
 * La tabla va en orden de prioridad: cada categoría tiene un bloque de [PASO] puntos, más alto cuanto
 * antes sale en la tabla, para que `uber eats` (restaurantes) gane a `uber` (transporte) y
 * `amazon prime` (suscripciones) a `amazon` (compras). Además, entre dos palabras que encajan, la que contiene a la
 * otra gana siempre ([Categorizador]): `repsol luz` (hogar) a `repsol` (transporte). Las reglas que se añadan desde la
 * app pueden usar cualquier prioridad intermedia. Los identificadores no cambian nunca: la app los siembra una vez, la
 * sincronización los une por id y una palabra nueva de la tabla llega a los móviles con la siguiente siembra.
 *
 * El orden de las categorías no se puede cambiar (las prioridades ya están guardadas en los móviles); dentro de cada
 * categoría, las palabras nuevas van al final.
 *
 * Son palabras de los extractos de los bancos españoles (Ibercaja pone el comercio detrás de «COMPRA TARJ.», «PAGO
 * MOVIL EN», «RECIBO»…), de las cadenas y comercios más comunes y de los conceptos que se escriben en un Bizum o una
 * transferencia («cena», «alquiler», «luz»). Lo que no tiene categoría propia en la app va a la más cercana: los viajes
 * y los hoteles a transporte, el gimnasio, la peluquería y el veterinario a salud, el ocio (cine, conciertos, entradas)
 * a compras, el colegio y la guardería a hogar, y las comisiones del banco y la gestoría a impuestos y tasas.
 */
object ReglasIniciales {
    const val PASO = 100

    private val TABLA: List<Pair<Categoria, List<String>>> = listOf(
        Categoria.NOMINA to listOf(
            "nomina", "salario", "payroll", "haberes",
            "salary", "gehalt", "lohn", "pension", "inss", "sepe", "prestacion por desempleo", "paga extra",
        ),
        Categoria.INTERESES to listOf(
            "interes", "intereses", "interest", "rendimiento",
            "dividendo", "dividend", "dividende", "zinsen", "zins", "remuneracion cuenta", "ausschuttung",
        ),
        Categoria.SUPERMERCADO to listOf(
            "mercadona", "carrefour", "lidl", "alcampo", "eroski", "aldi", "consum", "ahorramas",
            "hipercor", "supercor", "bonpreu", "condis", "dia",
            "supermercado", "hipermercado", "simply", "sabeco", "coviran", "gadis", "froiz", "masymas", "mas y mas",
            "spar", "caprabo", "el arbol", "lupa", "hiperber", "dialprix", "maxi dia", "supersol", "cash fresh",
            "costco", "makro", "bonarea", "bon area", "leclerc", "family cash", "amazon fresh", "mercado municipal",
            "mercado central", "fruteria", "carniceria", "pescaderia", "panaderia", "pasteleria", "charcuteria",
            "verduleria", "ultramarinos", "alimentacion", "horno", "mercadillo", "economato", "congelados",
            "la sirena", "ametller", "esclat", "plusfresc", "veritas", "primaprix", "aldi sud", "upper",
        ),
        Categoria.RESTAURANTES to listOf(
            "restaurante", "cafeteria", "glovo", "just eat", "uber eats", "mcdonald", "burger king",
            "telepizza", "foodhero", "bar",
            "restaurant", "rest", "bares", "gastrobar", "cerveceria", "taberna", "tasca", "meson", "asador", "braseria",
            "marisqueria", "pizzeria", "pizza", "kebab", "sushi", "wok", "burger", "hamburgueseria", "cafe", "cafes",
            "coffee", "starbucks", "tim hortons", "montaditos", "domino", "dominos", "fosters", "kfc", "taco bell", "vips", "ginos", "foster",
            "goiko", "the good burger", "lizarran", "tagliatella", "udon", "wagamama", "five guys", "popeyes",
            "rodilla", "granier", "dunkin", "krispy kreme", "llaollao", "heladeria", "chocolateria", "churreria",
            "vinoteca", "creperia", "deliveroo", "papa john", "subway", "la surena", "pub", "discoteca", "cocteleria",
            "catering", "menu del dia", "comida", "comidas", "cena", "cenas", "almuerzo", "desayuno", "aperitivo",
            "vermut", "cervezas", "copas", "tapas", "pinchos", "hosteleria", "bocateria",
        ),
        Categoria.TRANSPORTE to listOf(
            "renfe", "repsol", "cepsa", "galp", "gasolinera", "cabify", "uber", "metro", "emt", "alsa",
            "parking", "peaje", "bp",
            "estacion de servicio", "estacion servicio", "gasoleo", "gasolina", "carburante", "combustible", "shell",
            "petronor", "ballenoil", "plenoil", "petroprix", "esclatoil", "avia", "disa", "meroil", "q8", "moeve",
            "tamoil", "tmb", "fgc", "tram", "tranvia", "autobus", "bus", "avanza", "monbus", "tussam", "metrovalencia",
            "metro bilbao", "auvasa", "tuzsa", "abono transporte", "consorcio de transportes", "crtm", "bicimad",
            "bizi", "bicing", "valenbisi", "ouigo", "iryo", "avlo", "iberia", "vueling", "ryanair", "easyjet",
            "air europa", "volotea", "binter", "lufthansa", "air france", "klm", "aena", "blablacar", "taxi", "freenow",
            "free now", "bolt", "lime", "voi", "cooltra", "zity", "share now", "getaround", "aparcamiento", "saba",
            "empark", "telpark", "indigo", "zona azul", "autopista", "abertis", "audasa", "itv", "taller",
            "neumaticos", "norauto", "feu vert", "midas", "euromaster", "autolavado", "lavado de coches", "car wash",
            "alquiler de coches", "rent a car", "hertz", "avis", "europcar", "sixt", "goldcar", "record go",
            "ok mobility", "hotel", "hostal", "hostel", "booking", "airbnb", "expedia", "edreams", "logitravel",
            "halcon viajes", "viajes", "viaje", "melia", "parador", "camping", "apartamentos turisticos", "autoescuela",
        ),
        Categoria.HOGAR to listOf(
            "iberdrola", "endesa", "naturgy", "totalenergies", "holaluz", "agua", "comunidad", "alquiler",
            "hipoteca", "gas",
            "luz", "electricidad", "electrica", "repsol luz", "repsol electricidad", "repsol butano", "galp energia",
            "octopus energy", "som energia", "factor energia", "nexus energia", "gana energia", "curenergia",
            "energia xxi", "edp", "viesgo", "aldro", "audax", "gas natural", "nedgia", "redexis", "red de gas",
            "butano", "calefaccion", "canal de isabel", "emasesa", "aqualia", "aigues", "agbar", "emaya", "ecociudad",
            "administracion de fincas", "administrador de fincas", "arrendamiento", "leroy merlin", "bricomart",
            "bricodepot", "bauhaus", "ferreteria", "fontanero", "fontaneria", "electricista", "cerrajero",
            "cerrajeria", "tintoreria", "lavanderia", "jardineria", "mudanza", "trastero", "securitas", "prosegur",
            "verisure", "guarderia", "escuela infantil", "colegio", "academia", "universidad", "uned",
            "comedor escolar", "ampa", "limpieza del hogar",
        ),
        Categoria.TELEFONO to listOf(
            "movistar", "vodafone", "orange", "digi", "simyo", "pepephone", "o2", "masmovil", "lowi",
            "yoigo", "jazztel", "euskaltel", "telecable", "r cable", "adamo", "finetwork", "virgin telco", "lebara",
            "lycamobile", "llamaya", "hits mobile", "amena", "telefonica", "parlem", "avatel", "guuk", "fibra",
            "avanza fibra",
        ),
        Categoria.SUSCRIPCIONES to listOf(
            "netflix", "spotify", "hbo", "disney", "prime video", "amazon prime", "apple.com",
            "google storage", "youtube",
            "hbo max", "hbomax", "amazon music", "audible", "kindle unlimited", "apple music", "icloud", "itunes",
            "google one", "google play", "dazn", "movistar plus", "filmin", "atresplayer", "skyshowtime", "crunchyroll",
            "twitch", "patreon", "chatgpt", "openai", "microsoft 365", "office 365", "xbox", "playstation", "nintendo",
            "steam", "dropbox", "adobe", "canva", "linkedin", "duolingo", "strava", "notion", "1password", "nordvpn",
            "expressvpn", "github", "storytel", "suscripcion",
        ),
        Categoria.COMPRAS to listOf(
            "amazon", "zara", "el corte ingles", "decathlon", "ikea", "aliexpress", "shein", "primark",
            "mediamarkt",
            "media markt", "amzn", "ebay", "wallapop", "vinted", "temu", "miravia", "zalando", "asos", "about you",
            "mango", "pull&bear", "pull and bear", "bershka", "stradivarius", "massimo dutti", "oysho", "lefties",
            "h&m", "c&a", "kiabi", "springfield", "cortefiel", "women secret", "womensecret", "tezenis", "calzedonia",
            "intimissimi", "sprinter", "jd sports", "foot locker", "nike", "adidas", "fnac", "pccomponentes",
            "apple store", "worten", "jugueteria", "juguetes", "toys r us", "imaginarium", "casa del libro",
            "libreria", "papeleria", "abacus", "flying tiger", "tiger", "ale-hop", "primor", "druni",
            "sephora", "douglas", "perfumeria", "kiko", "rituals", "lush", "yves rocher", "tiendanimal", "kiwoko",
            "zooplus", "mascotas", "maisons du monde", "jysk", "conforama", "muebles", "joyeria", "relojeria",
            "floristeria", "regalo", "regalos", "bazar", "outlet", "sfera", "bimba y lola", "parfois", "misako",
            "pandora", "swarovski", "nespresso", "cine", "cines", "yelmo", "cinesa", "kinepolis", "ocine", "teatro",
            "ticketmaster", "entradas", "eventbrite", "museo", "portaventura", "port aventura", "parque warner",
            "parque de atracciones", "zoo", "aquarium", "oceanografic", "bolera", "escape room", "loterias",
        ),
        Categoria.SALUD to listOf(
            "farmacia", "clinica", "dentista", "sanitas", "adeslas", "dkv", "hospital", "optica",
            "hospitales", "parafarmacia", "medico", "centro medico", "policlinica", "fisioterapia", "fisio",
            "podologo", "podologia", "psicologo", "psicologia", "osteopata", "analisis clinicos", "quiron",
            "hm hospitales", "vithas", "asisa", "cigna", "opticalia", "general optica", "afflelou", "multiopticas",
            "visionlab", "gaes", "audifono", "ortopedia", "vitaldent", "dentix", "veterinario", "veterinaria",
            "gimnasio", "gym", "basic-fit", "mcfit", "anytime fitness", "altafit", "synergym", "go fit", "basicfit",
            "crossfit", "piscina", "polideportivo", "yoga", "pilates", "peluqueria", "barberia", "estetica",
            "manicura", "spa", "balneario", "masaje", "herbolario", "herboristeria",
        ),
        Categoria.SEGUROS to listOf(
            "seguro", "mapfre", "mutua", "axa", "allianz", "linea directa", "generali",
            "zurich", "reale", "pelayo", "catalana occidente", "santalucia", "santa lucia", "ocaso", "helvetia",
            "liberty", "verti", "caser", "fiatc", "aegon", "metlife", "nationale nederlanden", "plus ultra", "poliza",
        ),
        Categoria.IMPUESTOS to listOf(
            "agencia tributaria", "aeat", "ayuntamiento", "dgt", "hacienda", "tasa",
            "tasas", "tributos", "impuesto", "ibi", "ivtm", "irpf", "multa", "multas", "sancion", "seguridad social",
            "tgss", "cuota autonomo", "autonomos", "comunidad de madrid", "generalitat", "gobierno de aragon",
            "diputacion", "notaria", "notario", "registro de la propiedad", "registro mercantil", "gestoria",
            "asesoria", "comision", "comisiones", "descubierto", "intereses deudores", "cuota tarjeta",
            "cuota anual tarjeta", "mantenimiento cuenta", "custodia",
        ),
        Categoria.EFECTIVO to listOf(
            "cajero", "retirada", "atm",
            "reintegro", "disposicion de efectivo", "disposicion efectivo", "bargeld", "geldautomat",
        ),
        Categoria.BIZUM to listOf("bizum"),
    )

    /**
     * Palabras que solo cuentan como palabra entera: las cortas y las que van dentro de otras palabras corrientes
     * (`zara` no cae en «ZARAGOZA», `consum` en «CONSUMO», `hospital` en «L'HOSPITALET», `alsa` en «SALSA»). Sirven
     * igual si alguien las añade a mano.
     */
    val COMPLETAS: Set<String> = setOf(
        "dia", "bar", "bp", "gas",
        "zara", "consum", "alsa", "digi", "uber", "metro", "emt", "atm", "axa", "dkv", "o2", "hbo", "aeat", "dgt",
        "tasa", "tasas", "rest", "cafe", "cafes", "wok", "kfc", "vips", "ginos", "udon", "rodilla", "domino", "pub",
        "cena", "cenas", "comida", "comidas", "almuerzo", "desayuno", "aperitivo", "vermut", "cervezas", "copas",
        "tapas", "pinchos", "subway", "foster", "burger", "luz", "edp", "bus", "tram", "tmb", "fgc", "crtm", "bizi",
        "bolt", "lime", "voi", "klm", "saba", "indigo", "itv", "midas", "avis", "shell", "avia", "disa", "q8",
        "viaje", "viajes", "booking", "hostal", "hostel", "spar", "lupa", "horno", "upper", "inss", "sepe", "pension",
        "lohn", "zins", "ibi", "irpf", "multa", "multas", "spa", "gym", "yoga", "fisio", "kiko", "tiger", "pandora",
        "cine", "cines", "zoo", "entradas", "caser", "reale", "liberty", "fibra", "regalo", "regalos", "hospital",
        "ampa", "amena", "guuk", "simply", "mango", "nike", "lush", "asos", "temu", "notion", "canva", "adobe",
        "ocaso", "verti", "gaes", "asisa", "cigna", "outlet", "bazar", "sfera", "comision", "descubierto", "notario",
        "notaria", "gestoria", "asesoria", "reintegro", "meson", "bares", "veritas", "esclat", "makro", "melia",
        "iberia", "aena", "lowi",
    )

    /** Las reglas en el orden de la tabla, de más a menos prioridad. */
    val reglas: List<ReglaCategoria> = TABLA.flatMapIndexed { indice, (categoria, palabras) ->
        val prioridad = (TABLA.size - indice) * PASO
        palabras.map { palabra ->
            ReglaCategoria(
                id = "inicial-${categoria.id}-${palabra.replace(Regex("[^a-z0-9]+"), "-")}",
                palabra = palabra,
                categoria = categoria,
                prioridad = prioridad,
            )
        }
    }

    /** Si [regla] es una de las de fábrica (por su id): una palabra puesta por vosotros le gana a la de fábrica. */
    fun esInicial(regla: ReglaCategoria): Boolean = regla.id.startsWith(PREFIJO_ID)

    private const val PREFIJO_ID = "inicial-"
}
