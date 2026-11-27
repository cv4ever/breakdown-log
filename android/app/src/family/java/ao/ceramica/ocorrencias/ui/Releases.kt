package ao.ceramica.ocorrencias.ui

/** Newest first. Every release that changes what people see adds an entry (docs/release.md). */
val RELEASES = listOf(
    Release(
        9, "0.7.0", listOf(
            "Ao abrir um mês anterior: tempo parado por sector, as máquinas que avariaram mais vezes e o botão Exportar o mês, com o resumo pronto para o WhatsApp.",
            "Numa ocorrência, toque em Todas as avarias de… para ver o histórico dessa máquina.",
        ),
    ),
    Release(
        8, "0.6.0", listOf(
            "Os meses anteriores ficam numa só linha, com as ocorrências resolvidas a verde e as pendentes a vermelho. Toque no mês para as ver.",
            "Novo separador Outros, para o que fica fora dos sectores da linha.",
        ),
    ),
    Release(
        7, "0.5.0", listOf(
            "Menu › Exportar: todas as ocorrências numa tabela que abre no Excel, com ou sem fotografias, para enviar por WhatsApp ou email.",
            "Quando houver uma versão nova na Play, aparece aqui o botão Atualizar.",
        ),
    ),
    Release(
        6, "0.4.1", listOf(
            "Apagou por engano? Toque em Desfazer logo a seguir.",
            "Ao sair de uma ficha com alterações, a app pergunta antes de as perder.",
            "A lista avisa quando um filtro está a esconder ocorrências.",
        ),
    ),
    Release(5, "0.4.0", listOf("Pode apagar uma ocorrência: no detalhe (caixote) ou ao editar.")),
)
