package com.filipepimentel.andebolcast

/** Regras do zoom entre lentes. Não depende do Android, para poder ser testada à parte. */

data class Lente(
    val id: String,
    /** Distância focal a dividir pela largura do sensor: quanto menor, mais larga é a imagem. */
    val aproximacao: Float,
    val zoomMin: Float,
    val zoomMax: Float,
    /** Preenchido quando a lente só se alcança como parte de outra câmara. */
    val fisica: String? = null,
)

/** O zoom é sempre medido em relação à câmara principal, que é o 1×. */
data class PlanoZoom(val principal: Lente, val larga: Lente? = null) {
    /** Quanto a grande angular vale em relação à principal (por exemplo 0,6). */
    val fator: Float = larga?.let { it.aproximacao / principal.aproximacao } ?: 1f
    val min: Float get() = if (larga != null) fator * larga.zoomMin else principal.zoomMin
    val max: Float get() = principal.zoomMax

    /** Diz qual das lentes usar. A pequena folga evita saltar de uma para a outra. */
    fun usaLarga(zoom: Float, estaNaLarga: Boolean): Boolean =
        larga != null && zoom < if (estaNaLarga) 1.0f else 0.97f

    /** Valores de zoom possíveis sem mudar de lente. */
    fun faixa(naLarga: Boolean): ClosedFloatingPointRange<Float> =
        if (naLarga && larga != null) {
            min..maxOf(min, minOf(fator * larga.zoomMax, principal.zoomMax))
        } else {
            principal.zoomMin..principal.zoomMax
        }

    /** O valor a pedir à própria câmara. */
    fun razao(zoom: Float, naLarga: Boolean): Float =
        if (naLarga && larga != null) {
            (zoom / fator).coerceIn(larga.zoomMin, larga.zoomMax)
        } else {
            zoom.coerceIn(principal.zoomMin, principal.zoomMax)
        }

    companion object {
        /**
         * Se a câmara principal já vai abaixo de 1×, trata ela de tudo. Senão, procura entre
         * as outras câmaras traseiras a que apanha a imagem mais larga.
         */
        fun planear(principal: Lente, outras: List<Lente>): PlanoZoom {
            if (principal.zoomMin <= 0.95f) return PlanoZoom(principal)
            val larga = outras
                .filter { it.aproximacao / principal.aproximacao in 0.3f..0.85f }
                // Primeiro as câmaras completas; entre iguais, a mais larga
                .sortedWith(compareBy<Lente> { it.fisica != null }.thenBy { it.aproximacao })
                .firstOrNull()
            return PlanoZoom(principal, larga)
        }
    }
}
