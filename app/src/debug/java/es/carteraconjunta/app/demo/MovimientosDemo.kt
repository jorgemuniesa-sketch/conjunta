package es.carteraconjunta.app.demo

import es.carteraconjunta.app.datos.db.MovimientoE
import java.time.LocalDate
import kotlin.random.Random

/**
 * Un año de movimientos inventados con descripciones que reconocen las palabras clave iniciales, así que la
 * categoría es la misma si la app los vuelve a clasificar. Solo debug.
 */
internal object MovimientosDemo {

    private const val IB_P1 = "demo-ib-p1"
    private const val IB_P2 = "demo-ib-p2"
    private const val CONJ = "demo-ib-conj"
    private const val TR_P1 = "demo-tr-p1"
    private const val TR_P2 = "demo-tr-p2"

    fun crear(hoy: LocalDate, ahora: Long, origen: String): List<MovimientoE> {
        val azar = Random(42)
        val lista = mutableListOf<MovimientoE>()
        var n = 0

        fun mov(cuenta: String, fecha: LocalDate, centimos: Long, texto: String, categoria: String, par: String? = null) {
            if (fecha.isAfter(hoy)) return
            lista += MovimientoE(
                cuenta, "demo-${n++}", fecha.toString(), centimos, texto, null, "banco", categoria,
                if (par != null) "traspaso" else "auto", par, ahora, origen,
            )
        }

        fun traspaso(desde: String, hacia: String, fecha: LocalDate, centimos: Long, texto: String) {
            val par = "demo-par-${n}"
            mov(desde, fecha, -centimos, texto, "traspaso", par)
            mov(hacia, fecha, centimos, texto, "traspaso", par)
        }

        fun entre(desde: Int, hasta: Int) = azar.nextLong(desde.toLong(), hasta.toLong() + 1)

        DatosDemo.meses(hoy).forEach { mes ->
            fun dia(d: Int) = mes.atDay(d.coerceAtMost(mes.lengthOfMonth()))
            val diciembre = mes.monthValue == 12
            mov(IB_P1, dia(28), 215_000L + if (diciembre) 120_000L else 0L, "NOMINA EMPRESA DEMO SL", "nomina")
            mov(IB_P2, dia(30), 188_000L + if (mes.monthValue == 6) 95_000L else 0L, "TRANSFERENCIA NOMINA ESTUDIO DEMO", "nomina")
            traspaso(IB_P1, CONJ, dia(2), 90_000, "TRASPASO A CUENTA DE CASA")
            traspaso(IB_P2, CONJ, dia(2), 80_000, "TRASPASO A CUENTA DE CASA")
            traspaso(IB_P1, TR_P1, dia(3), 40_000, "TRASPASO A TRADE REPUBLIC")

            mov(CONJ, dia(3), -95_000, "RECIBO ALQUILER VIVIENDA", "hogar")
            mov(CONJ, dia(12), -entre(5_800, 9_600), "IBERDROLA CLIENTES RECIBO LUZ", "hogar")
            if (mes.monthValue % 2 == 0) mov(CONJ, dia(18), -entre(2_400, 3_400), "RECIBO AGUA MUNICIPAL", "hogar")
            mov(CONJ, dia(8), -4_500, "MOVISTAR FIBRA Y MOVIL", "telefono")
            mov(CONJ, dia(5), -3_200, "MAPFRE SEGURO HOGAR", "seguros")
            if (mes.monthValue == 4 || mes.monthValue == 11) mov(CONJ, dia(20), -32_000, "AYUNTAMIENTO IBI", "impuestos")
            listOf(4, 11, 18, 25).forEach { d -> mov(CONJ, dia(d), -entre(4_200, 11_800), "MERCADONA COMPRA", "supermercado") }
            listOf(9, 22).forEach { d -> mov(CONJ, dia(d), -entre(1_800, 5_600), "LIDL SUPERMERCADO", "supermercado") }
            repeat(azar.nextInt(2, 5)) {
                val quien = if (azar.nextBoolean()) IB_P1 else IB_P2
                mov(quien, dia(azar.nextInt(1, 29)), -entre(1_400, 6_800), listOf("RESTAURANTE LA PLAZA", "GLOVO PEDIDO", "CAFETERIA CENTRAL").random(azar), "restaurantes")
            }
            mov(IB_P1, dia(14), -entre(5_000, 7_200), "REPSOL ESTACION SERVICIO", "transporte")
            mov(IB_P2, dia(16), -entre(1_800, 3_200), "RENFE VIAJEROS", "transporte")
            mov(IB_P1, dia(6), -1_399, "NETFLIX.COM", "suscripciones")
            mov(IB_P2, dia(7), -1_099, "SPOTIFY", "suscripciones")
            repeat(azar.nextInt(1, 3)) {
                val quien = if (azar.nextBoolean()) IB_P1 else IB_P2
                mov(quien, dia(azar.nextInt(1, 29)), -entre(1_500, 9_000), listOf("AMAZON MARKETPLACE", "ZARA", "DECATHLON").random(azar), "compras")
            }
            if (azar.nextInt(3) == 0) mov(IB_P2, dia(azar.nextInt(1, 29)), -entre(900, 3_500), "FARMACIA DEL BARRIO", "salud")
            if (azar.nextInt(2) == 0) mov(IB_P1, dia(azar.nextInt(1, 29)), -5_000, "CAJERO RETIRADA EFECTIVO", "efectivo")
            if (azar.nextBoolean()) mov(IB_P2, dia(azar.nextInt(1, 29)), entre(1_000, 3_000), "BIZUM DE UN AMIGO CENA", "bizum")
            mov(TR_P1, dia(1), entre(150, 320), "Intereses", "intereses")
            mov(TR_P2, dia(1), entre(80, 160), "Intereses", "intereses")
        }
        return lista
    }
}
