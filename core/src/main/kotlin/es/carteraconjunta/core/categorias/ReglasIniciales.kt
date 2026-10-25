package es.carteraconjunta.core.categorias

import es.carteraconjunta.core.modelo.Categoria
import es.carteraconjunta.core.modelo.ReglaCategoria

/**
 * Palabras clave con las que empieza `category_rules` (tabla de *Categorías* en docs/PLAN.md).
 *
 * La tabla va en orden de prioridad: cada categoría tiene un bloque de [PASO] puntos, más alto cuanto antes sale en la
 * tabla. Primero los ingresos (solo valen para lo que entra: una nómina de Mercadona es una nómina), luego lo que dice
 * de qué es el gasto aunque lo pague una cadena que vende de todo (un hotel, una gasolinera: «E.S. CARREFOUR» es del
 * coche), después la comida, la casa y el resto, y al final lo general (compras), los impuestos, las comisiones, el
 * efectivo y los Bizum, para que el concepto de un Bizum («cena») diga de qué es. Además, entre dos palabras que encajan,
 * la que contiene a la otra gana siempre ([Categorizador]): `uber eats` (restaurantes) a `uber` (transporte), `amazon
 * prime` (suscripciones) a `amazon` (compras) y `repsol luz` (luz, agua y gas) a `repsol` (coche).
 *
 * Los identificadores (`inicial-<categoría>-<palabra>`) se siembran una vez en cada móvil y la sincronización los une
 * por id. Una palabra que cambia de categoría cambia de id: [ajustar] retira la de antes y pone la prioridad de su
 * categoría a las que se guardaron con otra, sin tocar lo que habéis decidido vosotros.
 *
 * Son palabras de los extractos de los bancos españoles (Ibercaja pone el comercio detrás de «COMPRA TARJ.», «PAGO
 * MOVIL EN», «RECIBO»…), de las cadenas y comercios más comunes y de los conceptos que se escriben en un Bizum o una
 * transferencia («cena», «alquiler», «luz»).
 */
object ReglasIniciales {
    const val PASO = 100

    private val TABLA: List<Pair<Categoria, List<String>>> = listOf(
        Categoria.NOMINA to listOf(
            "nomina", "salario", "payroll", "haberes", "salary", "gehalt", "lohn", "paga extra", "finiquito",
            "paga extraordinaria", "abono de nomina", "nominas",
        ),
        Categoria.AYUDAS to listOf(
            "sepe", "inss", "seguridad social", "prestacion por desempleo", "prestacion", "prestaciones", "pension",
            "subsidio", "ingreso minimo vital", "subvencion", "beca", "becas", "bono alquiler joven", "ayuda alquiler",
            "ayuda publica", "desempleo", "incapacidad temporal", "nacimiento y cuidado", "maternidad", "paternidad",
            "instituto nacional de la seguridad", "inem", "lanbide", "deduccion por maternidad", "cheque bebe",
        ),
        Categoria.INTERESES to listOf(
            "interes", "intereses", "interest", "rendimiento",
            "dividendo", "dividend", "dividende", "zinsen", "zins", "remuneracion cuenta", "ausschuttung",
            "remuneracion", "rendimientos",
        ),
        Categoria.VENTAS to listOf(
            "wallapop", "vinted", "milanuncios", "ebay", "vestiaire", "todocoleccion", "cash converters",
            "cex", "percentil", "chicfy", "micolet",
        ),
        Categoria.VIAJES to listOf(
            "hotel", "hostal", "hostel", "booking", "airbnb", "expedia", "edreams", "logitravel", "halcon viajes", "viajes",
            "viaje", "melia", "parador", "camping", "apartamentos turisticos", "alquiler de coches", "rent a car", "hertz",
            "avis", "europcar", "sixt", "goldcar", "record go", "ok mobility", "iberia lae", "iberia l.a.e", "iberia lineas aereas", "iberia.com", "iberia airlines", "vueling", "ryanair", "easyjet",
            "air europa", "volotea", "binter", "lufthansa", "air france", "klm",
            "hoteles", "aparthotel", "apartahotel", "albergue", "casa rural", "nh hotel", "nh collection", "hilton",
            "marriott", "barcelo hotel", "barcelo viajes", "riu hotel", "iberostar", "eurostars", "ac hotel", "ibis", "novotel", "accor", "b&b hotel",
            "catalonia hotel", "h10", "hesperia", "sercotel", "vincci", "silken", "room mate", "only you hotel", "vrbo",
            "homeaway", "trivago", "skyscanner", "lastminute", "rumbo", "destinia", "viajes el corte ingles",
            "el corte ingles viajes", "viajes carrefour", "carrefour viajes", "viajes eroski", "nautalia", "tui", "jet2",
            "transavia", "wizz air", "wizzair", "iberia express", "air nostrum", "norwegian", "tap air portugal",
            "emirates", "qatar airways", "turkish airlines", "british airways", "ita airways", "aer lingus", "duty free",
            "balearia", "trasmed", "fred olsen", "naviera armas", "grimaldi", "brittany ferries", "crucero", "cruceros",
            "royal caribbean", "agencia de viajes", "civitatis", "getyourguide", "enterprise rent", "centauro rent",
            "dollar rent", "travel", "alojamiento",
        ),
        Categoria.COCHE to listOf(
            "gasolinera", "repsol", "cepsa", "galp", "bp", "shell", "parking", "peaje", "estacion de servicio",
            "estacion servicio", "gasoleo", "gasolina", "gasoil", "carburante", "combustible", "petronor", "ballenoil",
            "plenoil", "petroprix", "esclatoil", "avia", "disa", "meroil", "q8", "moeve", "tamoil", "aparcamiento", "saba",
            "empark", "telpark", "indigo", "zona azul", "autopista", "abertis", "audasa", "itv", "taller mecanico", "talleres", "taller de coches", "taller del automovil", "taller de reparacion", "neumaticos",
            "norauto", "feu vert", "midas", "euromaster", "autolavado", "lavado de coches", "car wash",
            "aena", "easypark", "elparking", "parclick", "parkimeter", "aparcamientos", "estacionamiento regulado",
            "plaza de garaje", "alquiler garaje", "alquiler de garaje", "garaje", "via-t", "viat", "bip&drive",
            "bip drive", "autopistas", "aucat", "aumar", "ausol", "avasa", "aulesa", "accesos de madrid", "punto de recarga",
            "carga electrica", "recarga vehiculo", "zunder", "tesla", "ionity", "electromaps", "wenea", "endesa x",
            "iberdrola recarga", "applus itv", "veiasa", "sgs itv", "atisae", "carglass", "aurgi", "speedy", "confort auto",
            "point s", "first stop", "vulco", "oscaro", "autodoc", "recambios", "mecanico", "chapa y pintura",
            "elefante azul", "lavadero", "renting", "arval", "ayvens", "leaseplan", "alcampo gasolinera",
            "carrefour gasolinera", "eroski gasolinera", "gasolineras", "low cost gasolinera", "staroil", "bonarea gasolinera",
            "e.s.", "taller de neumaticos", "electromecanica",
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
            "alimerka", "coaliment", "bm supermercados", "hiperdino", "supeco", "cash ifa", "supermercados", "mercat",
            "nespresso", "tiendas dia", "carrefour express", "carrefour market", "eroski city", "mercado de abastos",
            "ecomarket", "uvesco", "lupa supermercados",         ),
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
            "tgb", "pans & company", "pans and company", "muerde la pasta", "pizza hut", "carls jr", "honest greens",
            "sidreria", "chiringuito", "restauracion", "gastroteca", "taperia", "bistro", "trattoria", "ramen",
            "poke", "food truck", "comida rapida", "ribs", "100 montaditos", "la mafia",
            "panaderia cafeteria", "takeaway", "take away", "too good to go",
        ),
        Categoria.TRANSPORTE to listOf(
            "renfe", "cabify", "uber", "metro", "emt", "alsa",
            "tmb", "fgc", "tram", "tranvia", "autobus", "bus", "avanza", "monbus", "tussam", "metrovalencia",
            "metro bilbao", "auvasa", "tuzsa", "abono transporte", "consorcio de transportes", "crtm", "bicimad",
            "bizi", "bicing", "valenbisi", "ouigo", "iryo", "avlo", "blablacar", "taxi", "freenow",
            "free now", "bolt", "lime", "voi", "cooltra", "zity", "share now", "getaround",
            "euskotren", "metro de madrid", "metro de sevilla", "metro de malaga", "cercanias", "rodalies", "feve",
            "ferrocarril", "ferrocarrils", "funicular", "metro ligero", "dbus", "bilbobus", "bizkaibus", "emtusa",
            "guaguas", "moventis", "sagales", "socibus", "arriva", "alsa grupo", "radio taxi", "radiotaxi", "pidetaxi",
            "mytaxi", "vtc", "tier", "dott", "yego", "muving", "ecooltra", "free2move", "wible", "tarjeta transporte",
            "billete", "billetes", "transportes urbanos", "autobuses", "tranvia de zaragoza", "trambaix", "tram alacant",
        ),
        Categoria.SUMINISTROS to listOf(
            "iberdrola", "endesa", "naturgy", "totalenergies", "holaluz", "agua", "gas",
            "luz", "electricidad", "electrica", "repsol luz", "repsol electricidad", "repsol butano", "galp energia",
            "octopus energy", "som energia", "factor energia", "nexus energia", "gana energia", "curenergia",
            "energia xxi", "edp", "viesgo", "aldro", "audax", "gas natural", "nedgia", "redexis", "red de gas",
            "butano", "calefaccion", "canal de isabel", "emasesa", "aqualia", "aigues", "agbar", "emaya", "ecociudad",
            "octopus", "lucera", "podo", "fenie energia", "bassols", "energia", "aguas de", "hidraqua", "facsa",
            "aquona", "global omnium", "emivasa", "amaem", "giahsa", "aljarafesa", "emacsa", "emasagra", "emalsa",
            "emmasa", "canal de isabel ii", "suministro electrico", "suministro de agua", "gasoil calefaccion",
            "propano", "e distribucion", "i-de redes", "repsol gas", "cepsa gas", "pellets", "aguas",
        ),
        Categoria.VIVIENDA to listOf(
            "alquiler", "hipoteca", "comunidad", "administracion de fincas", "administrador de fincas", "arrendamiento",
            "comunidad de propietarios", "comunidad prop", "cdad prop", "cuota comunidad", "derrama", "renta vivienda",
            "alquiler piso", "alquiler vivienda", "mensualidad alquiler", "prestamo hipotecario", "cuota hipoteca",
            "inmobiliaria", "fianza", "trastero", "fincas", "prestamo", "prestamos",
        ),
        Categoria.TELEFONO to listOf(
            "movistar", "vodafone", "orange", "digi", "simyo", "pepephone", "o2", "masmovil", "lowi",
            "yoigo", "jazztel", "euskaltel", "telecable", "r cable", "adamo", "finetwork", "virgin telco", "lebara",
            "lycamobile", "llamaya", "hits mobile", "amena", "telefonica", "parlem", "avatel", "guuk", "fibra",
            "avanza fibra",
            "republica movil", "silbo", "eurona", "telefonia", "embou", "aire networks", "procono",             "telefonica de espana", "orange espagne", "vodafone espana", "xfera", "fi network",
        ),
        Categoria.SUSCRIPCIONES to listOf(
            "netflix", "spotify", "hbo", "disney", "prime video", "amazon prime", "apple.com",
            "google storage", "youtube",
            "hbo max", "hbomax", "amazon music", "audible", "kindle unlimited", "apple music", "icloud", "itunes",
            "google one", "google play", "dazn", "movistar plus", "filmin", "atresplayer", "skyshowtime", "crunchyroll",
            "twitch", "patreon", "chatgpt", "openai", "microsoft 365", "office 365", "dropbox", "adobe", "canva",
            "linkedin", "strava", "notion", "1password", "nordvpn", "expressvpn", "github", "storytel", "suscripcion",
            "playstation plus", "ps plus", "xbox game pass", "game pass", "nintendo switch online", "ea play",
            "apple tv", "apple one", "apple arcade", "paramount", "rakuten tv", "tidal", "deezer", "qobuz", "scribd",
            "nubico", "kobo plus", "google workspace", "zoom", "slack", "evernote", "todoist", "lastpass", "bitwarden",
            "proton", "surfshark", "midjourney", "claude.ai", "anthropic", "perplexity", "tinder", "bumble", "meetic",
            "badoo", "subscription", "abonnement", "movistar+", "max.com", "kiosko y mas", "orbyt", "elpais",
            "el pais suscripcion", "eldiario", "el confidencial", "microsoft", "msft", "google cloud",
        ),
        Categoria.SEGUROS to listOf(
            "seguro", "mapfre", "mutua", "axa", "allianz", "linea directa", "generali",
            "zurich", "reale", "pelayo", "catalana occidente", "santalucia", "santa lucia", "ocaso", "helvetia",
            "liberty", "verti", "caser", "fiatc", "aegon", "metlife", "nationale nederlanden", "plus ultra", "poliza",
            "seguros", "aseguradora", "mutua madrilena", "segurcaixa", "vidacaixa", "bbva seguros", "santander seguros",
            "ibercaja vida", "ibercaja seguros", "genesis", "regal", "qualitas", "direct seguros", "fenix directo",
            "balumba", "occident", "arag", "race", "racc", "asefa",         ),
        Categoria.MASCOTAS to listOf(
            "veterinario", "veterinaria", "tiendanimal", "kiwoko", "zooplus", "mascotas",
            "mascota", "miscota", "clinica veterinaria", "hospital veterinario", "centro veterinario", "veterinarios",
            "vet", "peluqueria canina", "peluqueria de perros", "pienso", "piensos", "tienda de animales", "petshop",
            "pet shop", "bitiba", "maxi zoo", "maxizoo", "fressnapf", "seguro mascota", "seguro de mascotas",
            "seguro perro", "seguro gato", "santevet", "petplan", "barkibu", "protectora", "residencia canina",
            "guarderia canina", "adiestrador", "adiestramiento canino", "animalia", "animales",
        ),
        Categoria.SALUD to listOf(
            "farmacia", "clinica", "dentista", "sanitas", "adeslas", "dkv", "hospital", "optica",
            "hospitales", "parafarmacia", "medico", "centro medico", "policlinica", "fisioterapia", "fisio",
            "podologo", "podologia", "psicologo", "psicologia", "osteopata", "analisis clinicos", "quiron",
            "hm hospitales", "vithas", "asisa", "cigna", "opticalia", "general optica", "afflelou", "multiopticas",
            "visionlab", "gaes", "audifono", "ortopedia", "vitaldent", "dentix", "herbolario", "herboristeria",
            "farmacias", "farma", "laboratorio", "clinica dental", "dental", "odontologia", "ortodoncia",
            "oftalmologia", "oftalmologo", "ginecologo", "ginecologia", "pediatra", "dermatologo", "nutricionista",
            "logopeda", "fisioterapeuta", "quiropractico", "acupuntura", "centro de salud", "urgencias", "quironsalud",
            "mapfre salud", "caser salud", "sanitas dental", "optica 2000", "federopticos", "natural optics", "lentillas",
            "amplifon", "doctoralia", "top doctors", "terapia", "psiquiatra", "traumatologo", "radiologia", "ambulancia",
        ),
        Categoria.EDUCACION to listOf(
            "guarderia", "escuela infantil", "colegio", "academia", "universidad", "uned", "comedor escolar", "ampa",
            "autoescuela",
            "udemy", "coursera", "domestika", "platzi", "edx", "babbel", "duolingo", "busuu", "escuela oficial de idiomas",
            "eoi", "british council", "cambridge", "berlitz", "wall street english", "kids&us", "kids and us", "idiomas",
            "matricula", "tasas universitarias", "colegio mayor", "residencia universitaria", "escuela", "escola",
            "ikastola", "campus", "mba", "formacion", "curso", "cursos", "clases particulares",
            "material escolar", "libros de texto", "papeleria", "abacus", "uniforme escolar", "extraescolar",
            "extraescolares", "carnet de conducir", "ceac", "unir", "uoc", "universidad europea", "ilerna",
            "linkedin learning", "skillshare", "masterclass", "preply", "italki", "cambly", "educacion",
        ),
        Categoria.DEPORTE to listOf(
            "gimnasio", "gym", "basic-fit", "basicfit", "basic fit", "mcfit", "anytime fitness", "altafit", "synergym",
            "go fit", "crossfit", "piscina", "polideportivo", "yoga", "pilates", "decathlon", "sprinter",
            "dir", "club dir", "vivagym", "viva gym", "metropolitan", "o2 centro wellness", "holmes place", "fitboxing",
            "fitness", "forum sport", "decimas", "intersport", "deportes", "padel", "playtomic", "tenis",
            "golf", "club de golf", "club deportivo", "inscripcion carrera", "maraton", "triatlon", "rockthesport",
            "esqui", "forfait", "baqueira", "sierra nevada", "formigal", "grandvalira", "aramon", "estacion de esqui",
            "escalada", "rocodromo", "surf", "equitacion", "hipica", "deporte", "sports", "patronato municipal de deportes",
            "pmd", "fundacion deportiva", "gympass", "wellhub", "urban sports club", "classpass", "snap fitness",
            "smartfit", "body factory", "asics", "under armour", "padel nuestro", "zwift", "freeletics", "boxeo",
            "artes marciales", "natacion", "running",
        ),
        Categoria.CUIDADO_PERSONAL to listOf(
            "peluqueria", "barberia", "estetica", "perfumeria", "druni", "primor", "sephora", "douglas", "kiko",
            "rituals", "lush", "yves rocher", "manicura", "spa", "balneario", "masaje",
            "peluquero", "barber", "barbershop", "salon de belleza", "belleza", "beauty", "nails", "nail bar",
            "depilacion", "centro de estetica", "cosmetica", "cosmeticos", "the body shop", "mac cosmetics", "nyx",
            "freshly cosmetics", "perfumerias", "perfumerias arenal", "if perfumerias", "clarel", "bodybell", "juteco", "marvimundo",
            "kiko milano", "llongueras", "marco aldany", "jean louis david", "provost", "toni&guy", "wax", "masajes",
            "micropigmentacion", "tatuaje", "tattoo",
        ),
        Categoria.OCIO to listOf(
            "cine", "cines", "yelmo", "cinesa", "kinepolis", "ocine", "teatro", "ticketmaster", "entradas", "eventbrite",
            "museo", "portaventura", "port aventura", "parque warner", "parque de atracciones", "zoo", "aquarium",
            "oceanografic", "bolera", "escape room", "loterias", "playstation", "nintendo", "steam", "xbox",
            "libreria", "casa del libro",
            "fever", "taquilla", "atrapalo", "tickentradas", "dice", "wegow", "see tickets", "giglon", "concierto",
            "conciertos", "festival", "exposicion", "patrimonio nacional", "alhambra", "sagrada familia",
            "parques reunidos", "warner", "terra mitica", "isla magica", "siam park", "aqualand", "aquopolis", "faunia",
            "selwo", "bioparc", "loro parque", "acuario", "karting", "laser tag", "paintball", "bowling", "billar",
            "recreativos", "salon de juegos", "casino", "bingo", "loteria", "loterias y apuestas", "loteria nacional",
            "selae", "once", "cupon once", "cupon de la once", "cupones once", "bet365", "codere", "sportium", "bwin", "william hill", "luckia", "retabet", "pokerstars",
            "apuestas", "videojuegos", "epic games", "riot games", "blizzard", "ubisoft", "nintendo eshop", "psn",
            "playstation network", "auditorio", "palau de la musica", "teatro real", "liceu", "opera", "circo",
            "planetario", "cosmocaixa", "caixaforum", "karaoke", "comics", "comic", "vinilos", "ocio", "libros",
            "parque tematico", "parque acuatico", "multicines", "cinema", "minigolf",
        ),
        Categoria.ROPA to listOf(
            "zara", "mango", "pull&bear", "pull and bear", "bershka", "stradivarius", "massimo dutti", "oysho", "lefties",
            "h&m", "c&a", "kiabi", "springfield", "cortefiel", "women secret", "womensecret", "tezenis", "calzedonia",
            "intimissimi", "jd sports", "foot locker", "nike", "adidas", "zalando", "asos", "about you", "sfera",
            "bimba y lola", "parfois", "misako", "vinted", "primark", "shein",
            "uniqlo", "desigual", "pedro del hierro", "el ganso", "scalpers", "tommy hilfiger", "lacoste", "levi strauss",
            "levis", "guess", "pepe jeans", "salsa jeans", "punto roma", "naf naf", "promod", "pimkie", "superdry",
            "jack & jones", "jack and jones", "vero moda", "mayoral", "tuc tuc", "ropa", "moda", "zapateria", "zapatos",
            "calzados", "calzado", "deichmann", "skechers", "merkal", "pikolinos", "camper", "unisa", "geox", "clarks",
            "mascaro", "pretty ballerinas", "converse", "vans", "new balance", "puma", "humana", "boutique",             "lenceria", "textil", "the north face", "quiksilver", "bimba", "uterque", "hollister", "abercrombie",
            "benetton", "tendam", "inditex", "nude project", "carhartt", "kaotiko",
        ),
        Categoria.HOGAR to listOf(
            "ikea", "leroy merlin", "bricomart", "bricodepot", "brico depot", "bauhaus", "ferreteria", "fontanero",
            "fontaneria", "electricista", "cerrajero", "cerrajeria", "tintoreria", "lavanderia", "jardineria", "mudanza",
            "securitas", "prosegur", "verisure", "limpieza del hogar", "maisons du monde", "jysk", "conforama", "muebles",
            "tiger", "flying tiger",
            "leroy", "aki bricolaje", "bricoking", "bricogroup", "obramat", "zara home", "h&m home", "kave home", "westwing",
            "sklum", "la oca", "mueble", "colchon", "colchones", "colchoneria", "pikolin", "electrodomesticos", "milar",
            "tien21", "menaje", "drogueria", "servicio domestico", "empleada de hogar", "empleada hogar", "asistenta",
            "limpiadora", "jardin", "vivero", "viveros", "verdecora", "decoracion", "cortinas", "carpinteria",
            "cristaleria", "persianas", "reformas", "reforma", "albanil", "pintor", "climatizacion", "aire acondicionado",
            "casa shops", "mantenimiento caldera", "revision caldera", "bricolaje", "home", "hogar", "lavanderia autoservicio", "el corte ingles hogar", "maisons",
            "becara", "banak", "habitat", "cocinas", "fontaneros", "alarma", "ventanas", "muebleria",
        ),
        Categoria.REGALOS to listOf(
            "floristeria", "regalo", "regalos",
            "interflora", "floristerias", "floreria", "cruz roja", "caritas", "unicef", "medicos sin fronteras",
            "save the children", "intermon", "oxfam", "greenpeace", "wwf", "acnur", "aldeas infantiles", "manos unidas",
            "amnistia internacional", "ayuda en accion", "plan international", "vicente ferrer", "donativo", "donacion",
            "donaciones", "ong", "aecc", "contra el cancer", "banco de alimentos", "teaming", "gofundme", "lista de bodas",
            "smartbox", "wonderbox", "la vida es bella", "parroquia", "iglesia", "limosna", "arzobispado", "obispado",
            "socio protector", "colvin", "tarjeta regalo",
        ),
        Categoria.COMPRAS to listOf(
            "amazon", "el corte ingles", "aliexpress", "mediamarkt",
            "media markt", "amzn", "ebay", "wallapop", "temu", "miravia", "fnac", "pccomponentes",
            "apple store", "worten", "jugueteria", "juguetes", "toys r us", "imaginarium", "ale-hop", "joyeria",
            "relojeria", "outlet", "bazar", "pandora", "swarovski",
            "dealz", "tedi", "pepco", "miniso", "hiperasia", "xiaomi", "mi store", "samsung", "phone house", "k-tuin",
            "coolmod", "back market", "etsy", "joom", "wish.com", "estanco", "tabaco", "tabacos", "expendeduria",
            "kiosko", "quiosco", "prensa", "correos", "tous", "agatha", "electronica", "informatica",             "lightinthebox", "action", "cecotec", "game", "toysrus", "centro comercial",
            "grandes almacenes", "tienda", "tiendas", "store", "shop",         ),
        Categoria.IMPUESTOS to listOf(
            "agencia tributaria", "aeat", "ayuntamiento", "dgt", "hacienda", "tasa",
            "tasas", "tributos", "impuesto", "ibi", "ivtm", "irpf", "multa", "multas", "sancion", "seguridad social",
            "tgss", "cuota autonomo", "autonomos", "comunidad de madrid", "generalitat", "gobierno de aragon",
            "diputacion", "notaria", "notario", "registro de la propiedad", "registro mercantil", "gestoria",
            "asesoria",
            "impuestos", "declaracion de la renta", "impuesto de circulacion", "traccion mecanica", "basura", "basuras",
            "plusvalia", "itp", "ajd", "atib", "tributs", "recaudacion", "gestion tributaria", "organismo autonomo",
            "suma gestion", "junta de andalucia", "xunta", "gobierno vasco", "diputacion foral", "consell", "cabildo",
            "gobierno de canarias", "junta de castilla", "principado de asturias", "region de murcia",
            "gobierno de navarra", "jefatura de trafico", "colegio oficial", "ajuntament", "concello", "udala",
            "modelo 130", "modelo 303", "ministerio", "tesoreria general", "bienes inmuebles",
        ),
        Categoria.COMISIONES to listOf(
            "comision", "comisiones", "descubierto", "intereses deudores", "cuota tarjeta", "cuota anual tarjeta",
            "mantenimiento cuenta", "custodia",
            "mantenimiento de cuenta", "cuota de mantenimiento", "gastos de mantenimiento", "cuota de tarjeta",
            "cuota anual", "emision tarjeta", "emision de tarjeta", "renovacion tarjeta", "gastos de reclamacion",
            "reclamacion de posiciones", "posicion deudora", "intereses de demora", "demora", "gastos bancarios",
            "gastos de correo", "gastos transferencia", "comision transferencia", "excedido", "exceso de limite",
            "mantenimiento", "gastos de gestion", "cambio de divisa", "tarifa de servicio", "servicio de cuenta",
            "prestamo personal", "prestamo consumo", "prestamo coche", "credito personal", "credito consumo", "cetelem",
            "cofidis", "santander consumer", "financiacion", "financiera", "oney", "aplazame", "sequra",
        ),
        Categoria.EFECTIVO to listOf(
            "cajero", "retirada", "atm",
            "reintegro", "disposicion de efectivo", "disposicion efectivo", "bargeld", "geldautomat",
            "retirada de efectivo", "retirada efectivo", "reintegro cajero", "cash withdrawal", "cajero automatico",
            "euronet", "sacar dinero",
        ),
        Categoria.BIZUM to listOf("bizum"),
    )

    /**
     * Palabras que solo cuentan como palabra entera: las cortas y las que van dentro de otras palabras corrientes
     * (`zara` no cae en «ZARAGOZA», `consum` en «CONSUMO», `hospital` en «L'HOSPITALET», `alsa` en «SALSA», `opera` en
     * «OPERACION», `curso` en «RECURSOS», `agua` en «AGUADO», `mueble` en «INMUEBLES»). Sirven igual si alguien las
     * añade a mano.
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
        // Desde la versión 3, cuarta tanda (todas las categorías).
        "cex", "beca", "becas", "inem", "tui", "ibis", "h10", "jet2", "rumbo", "accor", "viat", "tesla", "mercat",
        "poke", "ramen", "tgb", "ribs", "billete", "billetes", "tier", "dott", "yego", "vtc", "feve", "arriva", "podo",
        "lucera", "silbo", "zoom", "slack", "proton", "regal", "genesis", "race", "racc", "arag", "vet", "eoi", "edx",
        "unir", "uoc", "mba", "ceac", "curso", "cursos", "campus", "dir", "pmd", "golf", "esqui", "surf", "wax", "nyx",
        "once", "dice", "fever", "psn", "opera", "circo", "ocio", "ropa", "moda", "puma", "guess", "vans", "camper",
        "unisa", "humana", "home", "habitat", "milar", "ong", "tous", "action", "game", "store", "shop", "tedi", "itp",
        "ajd", "atib", "aecc", "wwf", "acnur", "smartfit",
        // Revisión de octubre de 2026: iban dentro de apellidos, pueblos y palabras corrientes («AGUADO», «AGUADULCE»,
        // «INMUEBLES», «INTERESANTE», «ACCIDENTAL», «VALDIVIA», «COCINEROS», «NOMINATIVO»).
        "agua", "aguas", "mueble", "muebles", "interes", "dental", "aldi", "ocine", "nomina", "nominas",
        // Segunda tanda de la revisión: «E.S.» (estación de servicio) no puede ir pegada a otra palabra («JOSE.S.»).
        "e.s.", "oney",
    )

    /**
     * Las reglas en el orden de la tabla, de más a menos prioridad. El id sale de la categoría y la palabra con lo que no
     * es letra o cifra cambiado por un guion; si dos palabras de una categoría dan el mismo («basic-fit» y «basic fit»),
     * la que va después lleva además `-2`, `-3`…: los ids que ya estaban no cambian.
     */
    val reglas: List<ReglaCategoria> = run {
        val usados = HashSet<String>()
        TABLA.flatMapIndexed { indice, (categoria, palabras) ->
            val prioridad = (TABLA.size - indice) * PASO
            palabras.map { palabra ->
                val base = "inicial-${categoria.id}-${palabra.replace(Regex("[^a-z0-9]+"), "-")}"
                val id = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }.first { usados.add(it) }
                ReglaCategoria(id = id, palabra = palabra, categoria = categoria, prioridad = prioridad)
            }
        }
    }

    /** La prioridad de cada categoría de la tabla: la de su bloque. */
    private val BLOQUES: Map<Categoria, Int> = TABLA.withIndex().associate { (indice, fila) -> fila.first to (TABLA.size - indice) * PASO }

    /** Las categorías con palabras de fábrica, en el orden de la tabla (de más a menos prioridad). */
    val CATEGORIAS: List<Categoria> = TABLA.map { it.first }

    /**
     * La prioridad de una palabra de [categoria], de fábrica o puesta por vosotros: la del bloque de su categoría.
     * Inversión y traspaso, que no tienen palabras de fábrica, van en el último bloque; otros gastos y otros ingresos,
     * por debajo de todas ([Categorizador.PRIORIDAD_MINIMA]), para que cualquier otra les gane.
     */
    fun prioridadDe(categoria: Categoria): Int = when (categoria) {
        Categoria.OTROS_GASTOS, Categoria.OTROS_INGRESOS -> Categorizador.PRIORIDAD_MINIMA
        else -> BLOQUES[categoria] ?: PASO
    }

    /** Si [regla] es una de las de fábrica (por su id): una palabra puesta por vosotros le gana a la de fábrica. */
    fun esInicial(regla: ReglaCategoria): Boolean = esInicial(regla.id)

    /** Si el id es el de una regla de fábrica, esté o no en la tabla de ahora. */
    fun esInicial(id: String): Boolean = id.startsWith(PREFIJO_ID)

    private const val PREFIJO_ID = "inicial-"

    /** `actualizado_en` de las reglas sembradas: más antiguo que cualquier cambio real. */
    const val SIEMBRA = 0L

    /** Una fila de `category_rules` tal como está guardada, para [ajustar]. */
    data class Fila(
        val id: String,
        val palabra: String,
        val categoria: String,
        val prioridad: Int,
        val actualizadoEn: Long,
        val borrado: Boolean,
        /** El móvil que la escribió; la nueva que sale de otra lleva el de esa, para que los dos móviles hagan la misma. */
        val origen: String = "",
    )

    /**
     * Lo que hay que cambiar en las reglas guardadas para que encajen con la tabla de ahora, sin tocar lo que habéis
     * decidido. Devuelve solo las filas que cambian (y las nuevas), con el mismo `actualizado_en` que tenían: los dos
     * móviles hacen el mismo ajuste con los mismos datos, y así cualquier cambio vuestro posterior (un borrado en el otro
     * móvil, por ejemplo) sigue ganando en la unión. Es idempotente.
     *
     * - Una palabra de fábrica que ya no está en la tabla (cambió de categoría y con ella de id, o se quitó) se retira
     *   (`borrado`). Si alguien la había vuelto a poner a mano (su `actualizado_en` no es el de la siembra), se queda como
     *   palabra vuestra de su misma categoría (`propia-<categoría>-<palabra>`), que es lo que hace la app con una palabra
     *   que añadís; la de fábrica, si está en otra categoría, deja de valer frente a la vuestra.
     * - Cualquier palabra viva (de fábrica o vuestra) de una categoría conocida que no lleva la prioridad del bloque de
     *   su categoría ([prioridadDe]) pasa a llevarla: el orden de la tabla ha cambiado y las palabras que añadís van
     *   siempre en el bloque de su categoría. Las de prioridad mínima (dejar un comercio como está) no se tocan.
     *
     * Las borradas se quedan como están, y las de una categoría que esta versión no conoce, también.
     */
    fun ajustar(filas: List<Fila>): List<Fila> {
        val deLaTabla = reglas.associateBy { it.id }
        val vivas = filas.filter { !it.borrado }.mapTo(HashSet()) { it.id }
        val cambios = LinkedHashMap<String, Fila>()
        for (fila in filas) {
            if (fila.borrado) continue
            val categoria = Categoria.deId(fila.categoria) ?: continue
            if (esInicial(fila.id) && fila.id !in deLaTabla) {
                cambios[fila.id] = fila.copy(borrado = true)
                if (fila.actualizadoEn != SIEMBRA) {
                    val palabra = Texto.normalizar(fila.palabra)
                    val propia = "propia-${categoria.id}-$palabra"
                    if (propia !in vivas && propia !in cambios && palabra.isNotEmpty()) {
                        cambios[propia] = Fila(propia, palabra, categoria.id, prioridadDe(categoria), fila.actualizadoEn, borrado = false, fila.origen)
                    }
                }
                continue
            }
            if (fila.prioridad <= Categorizador.PRIORIDAD_MINIMA) continue
            val prioridad = deLaTabla[fila.id]?.prioridad ?: prioridadDe(categoria)
            if (fila.prioridad != prioridad) cambios[fila.id] = fila.copy(prioridad = prioridad)
        }
        return cambios.values.toList()
    }
}
