package com.spamfilter.app.data

object CallerInfo {
    private val cities = mapOf(
        "02" to "Milano", "06" to "Roma", "011" to "Torino", "010" to "Genova",
        "051" to "Bologna", "055" to "Firenze", "041" to "Venezia", "049" to "Padova",
        "045" to "Verona", "0432" to "Udine", "040" to "Trieste", "0422" to "Treviso",
        "0434" to "Pordenone", "0438" to "Belluno", "030" to "Brescia", "035" to "Bergamo",
        "031" to "Como", "0332" to "Varese", "039" to "Monza", "02" to "Milano",
        "0321" to "Novara", "0322" to "Vercelli", "0165" to "Aosta", "0131" to "Alessandria",
        "0141" to "Asti", "0171" to "Cuneo", "0121" to "Pinerolo", "0125" to "Ivrea",
        "0142" to "Casale Monferrato", "0143" to "Acqui Terme", "0185" to "Chiavari",
        "0187" to "La Spezia", "019" to "Savona", "050" to "Pisa", "0571" to "Empoli",
        "0574" to "Prato", "0575" to "Arezzo", "0577" to "Siena", "0578" to "Chianciano",
        "0583" to "Lucca", "0586" to "Livorno", "0587" to "Pontedera", "0564" to "Grosseto",
        "0565" to "Piombino", "0566" to "Follonica", "0532" to "Ferrara", "0536" to "Modena",
        "059" to "Modena", "0521" to "Parma", "0522" to "Reggio Emilia", "0523" to "Piacenza",
        "0524" to "Fidenza", "0541" to "Rimini", "0544" to "Ravenna", "0547" to "Cesena",
        "0543" to "Forli", "0545" to "Faenza", "0546" to "Lugo", "051" to "Bologna",
        "070" to "Cagliari", "0781" to "Sassari", "0782" to "Nuoro", "0783" to "Oristano",
        "0784" to "Olbia", "079" to "Sassari", "071" to "Ancona", "0721" to "Pesaro",
        "0722" to "Urbino", "0731" to "Macerata", "0733" to "Macerata", "0734" to "Fermo",
        "0735" to "San Benedetto del Tronto", "0736" to "Ascoli Piceno", "0742" to "Perugia",
        "0743" to "Terni", "0744" to "Terni", "0746" to "Rieti", "075" to "Perugia",
        "0761" to "Viterbo", "0763" to "Civitavecchia", "0766" to "Civitavecchia",
        "0771" to "Latina", "0773" to "Latina", "0774" to "Tivoli", "0775" to "Frosinone",
        "0776" to "Cassino", "080" to "Bari", "081" to "Napoli", "0823" to "Caserta",
        "0824" to "Benevento", "0825" to "Avellino", "0828" to "Salerno", "0831" to "Brindisi",
        "0832" to "Lecce", "0833" to "Gallipoli", "0835" to "Matera", "0836" to "Taranto",
        "085" to "Pescara", "0861" to "Teramo", "0862" to "L'Aquila", "0863" to "Avezzano",
        "0864" to "Sulmona", "0865" to "Isernia", "0871" to "Chieti", "0872" to "Vasto",
        "0873" to "Lanciano", "0874" to "Campobasso", "0875" to "Termoli", "0881" to "Foggia",
        "0882" to "San Severo", "0883" to "Lucera", "0884" to "Manfredonia", "0885" to "Cerignola",
        "090" to "Messina", "091" to "Palermo", "0921" to "Palermo", "0922" to "Agrigento",
        "0923" to "Trapani", "0924" to "Marsala", "0925" to "Sciacca", "0931" to "Siracusa",
        "0932" to "Ragusa", "0933" to "Vittoria", "0934" to "Gela", "0935" to "Enna",
        "0941" to "Barcellona Pozzo di Gotto", "0942" to "Taormina", "095" to "Catania",
        "0961" to "Catanzaro", "0962" to "Crotone", "0963" to "Vibo Valentia",
        "0964" to "Locri", "0965" to "Reggio Calabria", "0966" to "Siderno",
        "0967" to "Paola", "0968" to "Lamezia Terme", "0971" to "Potenza",
        "0972" to "Melfi", "0973" to "Lauria", "0974" to "Sapri", "0975" to "Sala Consilina",
        "0976" to "Venosa", "0981" to "Cosenza", "0982" to "Paola", "0983" to "Castrovillari",
        "0984" to "Cosenza", "0985" to "Rossano", "099" to "Taranto"
    )

    fun info(number: String): String? {
        val d = Rules.digits(number)
        if (d.length < 6) return null
        val national = when {
            d.startsWith("39") && d.length >= 11 -> d.drop(2)
            d.startsWith("0039") -> d.drop(4)
            else -> d
        }
        // Numero mobile
        if (national.startsWith("3") && national.length >= 9) {
            val prefix = national.take(3)
            return "Cellulare ($prefix)"
        }
        // Numero fisso: cerca prefisso più lungo
        for (len in 4 downTo 2) {
            if (national.length >= len) {
                val p = national.take(len)
                val city = cities[p]
                if (city != null) return "Fisso: $city ($p)"
            }
        }
        return null
    }
}
