package ao.ceramica.ocorrencias.data

/** Starting lists for a new log. Ids are fixed per template; sectors and types added later get random ids. */
object Templates {
    /**
     * Paulo's factory (feedback 1 and 4 in docs/origin.md): the family build's fixed lists, never offered in the public
     * app (Carlos, 2026-11-25). The family build uses these ids; never change them.
     */
    val CERAMICS = Catalog(
        name = "Fábrica de cerâmica",
        place = "uma fábrica de cerâmica",
        sectors = listOf(
            Sector("fab", "Fabricação"),
            Sector("estufa", "Estufa"),
            Sector("carga", "Carga de vagonas"),
            Sector("entrada", "Entrada forno"),
            Sector("forno", "Forno"),
            Sector("saida", "Saída forno"),
            Sector("descarga", "Descarga"),
            Sector("outros", "Outros"),
        ),
        types = listOf(FaultType("mec", "Mecânica"), FaultType("ele", "Eléctrica")),
        machineExamples = listOf("extrusora", "queimador 3", "carril de entrada", "empurrador hidráulico"),
    )

    val FACTORY = Catalog(
        name = "Fábrica",
        place = "uma fábrica",
        sectors = listOf(
            Sector("producao", "Produção"),
            Sector("embalagem", "Embalagem"),
            Sector("armazem", "Armazém"),
            Sector("utilidades", "Utilidades"),
            Sector("outros", "Outros"),
        ),
        types = listOf(FaultType("mec", "Mecânica"), FaultType("ele", "Eléctrica")),
        machineExamples = listOf("linha 2", "compressor", "empilhador", "tapete de saída"),
    )

    val BUILDING = Catalog(
        name = "Edifício ou condomínio",
        place = "um edifício",
        sectors = listOf(
            Sector("entrada", "Entrada e garagem"),
            Sector("pisos", "Pisos"),
            Sector("cobertura", "Cobertura"),
            Sector("exterior", "Exterior"),
            Sector("outros", "Outros"),
        ),
        types = listOf(
            FaultType("canalizacao", "Canalização"),
            FaultType("ele", "Eléctrica"),
            FaultType("clima", "Climatização"),
            FaultType("construcao", "Construção"),
        ),
        machineExamples = listOf("elevador", "bomba de água", "portão da garagem", "quadro eléctrico"),
    )

    val FLEET = Catalog(
        name = "Frota de veículos",
        place = "uma frota de veículos",
        sectors = listOf(
            Sector("ligeiros", "Ligeiros"),
            Sector("pesados", "Pesados"),
            Sector("maquinas", "Máquinas"),
            Sector("outros", "Outros"),
        ),
        types = listOf(
            FaultType("mec", "Mecânica"),
            FaultType("ele", "Eléctrica"),
            FaultType("pneus", "Pneus"),
            FaultType("carrocaria", "Carroçaria"),
        ),
        machineExamples = listOf("camião 12", "carrinha de entregas", "retroescavadora", "empilhador 2"),
    )

    val RESTAURANT = Catalog(
        name = "Restaurante ou cozinha",
        place = "um restaurante",
        sectors = listOf(
            Sector("cozinha", "Cozinha"),
            Sector("sala", "Sala"),
            Sector("bar", "Bar"),
            Sector("armazem", "Armazém"),
            Sector("outros", "Outros"),
        ),
        types = listOf(
            FaultType("frio", "Frio"),
            FaultType("ele", "Eléctrica"),
            FaultType("gas", "Gás"),
            FaultType("canalizacao", "Canalização"),
        ),
        machineExamples = listOf("câmara frigorífica", "forno combinado", "máquina de lavar loiça", "exaustor"),
    )

    val FACTORY_EN = Catalog(
        name = "Factory",
        place = "a factory",
        sectors = listOf(
            Sector("producao", "Production"),
            Sector("embalagem", "Packaging"),
            Sector("armazem", "Warehouse"),
            Sector("utilidades", "Utilities"),
            Sector("outros", "Other"),
        ),
        types = listOf(FaultType("mec", "Mechanical"), FaultType("ele", "Electrical")),
        machineExamples = listOf("line 2", "compressor", "forklift", "outfeed conveyor"),
    )

    val BUILDING_EN = Catalog(
        name = "Building",
        place = "a building",
        sectors = listOf(
            Sector("entrada", "Entrance and garage"),
            Sector("pisos", "Floors"),
            Sector("cobertura", "Roof"),
            Sector("exterior", "Outside"),
            Sector("outros", "Other"),
        ),
        types = listOf(
            FaultType("canalizacao", "Plumbing"),
            FaultType("ele", "Electrical"),
            FaultType("clima", "Heating and cooling"),
            FaultType("construcao", "Building work"),
        ),
        machineExamples = listOf("lift", "water pump", "garage door", "electrical panel"),
    )

    val FLEET_EN = Catalog(
        name = "Vehicle fleet",
        place = "a vehicle fleet",
        sectors = listOf(
            Sector("ligeiros", "Cars and vans"),
            Sector("pesados", "Trucks"),
            Sector("maquinas", "Machinery"),
            Sector("outros", "Other"),
        ),
        types = listOf(
            FaultType("mec", "Mechanical"),
            FaultType("ele", "Electrical"),
            FaultType("pneus", "Tyres"),
            FaultType("carrocaria", "Bodywork"),
        ),
        machineExamples = listOf("truck 12", "delivery van", "backhoe", "forklift 2"),
    )

    val RESTAURANT_EN = Catalog(
        name = "Restaurant or kitchen",
        place = "a restaurant",
        sectors = listOf(
            Sector("cozinha", "Kitchen"),
            Sector("sala", "Dining room"),
            Sector("bar", "Bar"),
            Sector("armazem", "Storeroom"),
            Sector("outros", "Other"),
        ),
        types = listOf(
            FaultType("frio", "Refrigeration"),
            FaultType("ele", "Electrical"),
            FaultType("gas", "Gas"),
            FaultType("canalizacao", "Plumbing"),
        ),
        machineExamples = listOf("walk-in fridge", "combi oven", "dishwasher", "extractor hood"),
    )

    /** The public app's first-open choices, in the app's language ("pt" or "en"). */
    fun all(language: String) =
        if (language == "pt") listOf(FACTORY, BUILDING, FLEET, RESTAURANT) else listOf(FACTORY_EN, BUILDING_EN, FLEET_EN, RESTAURANT_EN)
}
