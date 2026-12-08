package br.com.igrejabatistaimagem.consolidacao.service;

import org.springframework.util.StringUtils;

import br.com.igrejabatistaimagem.consolidacao.enums.StatusPrimeiroEnvio;

public final class ClassificadorFalhasWhatsapp {

    private static final Falha DESCONHECIDA = new Falha(
            "DESCONHECIDA",
            "Falha não classificada pelo código recebido. A causa não pode ser inferida apenas pelos dados disponíveis.",
            "Peça ao responsável técnico que confirme a causa antes de qualquer nova tentativa.",
            false);

    private ClassificadorFalhasWhatsapp() {
    }

    public static String categoria(String codigo) {
        return classificar(codigo).categoria();
    }

    public static String categoriaPersistida(String categoria) {
        return switch (categoria) {
            case "TEMPLATE", "CONFIGURACAO" -> "INTEGRACAO";
            default -> categoria;
        };
    }

    static boolean permiteReenvio(String codigo) {
        return classificar(codigo).permiteReenvio();
    }

    public static String descricaoSimplificada(String codigo) {
        return classificar(codigo).motivo();
    }

    public static String orientacao(String codigo) {
        return classificar(codigo).orientacao();
    }

    static String motivoBloqueioReenvio(String codigo) {
        return "Esta falha não está liberada para nova tentativa. " + orientacao(codigo);
    }

    private static Falha classificar(String codigo) {
        if (!StringUtils.hasText(codigo)) return DESCONHECIDA;
        return switch (codigo) {
            case "130429" -> new Falha(
                    "INTEGRACAO",
                    "O limite de envio da Meta foi atingido.",
                    "Aguarde o limite normalizar e reduza a frequência. Depois, a secretaria pode solicitar uma nova tentativa manual.",
                    true);
            case "131016" -> new Falha(
                    "INTEGRACAO",
                    "O serviço do WhatsApp está temporariamente indisponível.",
                    "Verifique o estado da plataforma e aguarde a recuperação. Depois, a secretaria pode solicitar uma nova tentativa manual.",
                    true);
            case "131000" -> new Falha(
                    "INTEGRACAO",
                    "A Meta informou uma falha inesperada no envio.",
                    "Confirme que a falha foi retornada pela Meta. Se persistir após uma tentativa manual, consulte o suporte da Meta.",
                    true);
            case "131009" -> new Falha(
                    "CONFIGURACAO",
                    "Um ou mais valores da solicitação são inválidos.",
                    "Revise os parâmetros enviados pela integração; não presuma que o telefone esteja incorreto.",
                    false);
            case "131008", "100" -> new Falha(
                    "CONFIGURACAO",
                    "A solicitação está incompleta ou contém um parâmetro não aceito.",
                    "Revise os parâmetros exigidos e o formato esperado pelo endpoint da Meta.",
                    false);
            case "131021" -> new Falha(
                    "DESTINATARIO",
                    "O número remetente é igual ao número destinatário.",
                    "Corrija o destinatário para usar um número diferente do número comercial.",
                    false);
            case "131026" -> new Falha(
                    "DESTINATARIO",
                    "A Meta não conseguiu entregar a mensagem. Pode haver uma condição no número, nos termos ou na versão do WhatsApp.",
                    "Confirme por outro canal se a pessoa pode receber mensagens, aceitou os termos e atualizou o WhatsApp. A falha, sozinha, não confirma que o número não tenha WhatsApp.",
                    false);
            case "130403" -> new Falha(
                    "DESTINATARIO",
                    "A empresa bloqueou o destinatário no WhatsApp.",
                    "Desbloqueie o destinatário antes de qualquer novo envio.",
                    false);
            case "131042" -> new Falha(
                    "INTEGRACAO",
                    "Há um problema com o meio de pagamento da conta WhatsApp Business.",
                    "Revise a forma de pagamento, a conta de cobrança e os limites antes de solicitar outro envio.",
                    false);
            case "134011" -> new Falha(
                    "INTEGRACAO",
                    "A aceitação dos termos do WhatsApp Payments está pendente.",
                    "Aceite os termos pelo link informado pela Meta antes de solicitar outro envio.",
                    false);
            case "130472" -> new Falha(
                    "CONFIGURACAO",
                    "A mensagem não foi enviada por uma condição de experimento da Meta.",
                    "Revise a configuração e as condições do experimento antes de tentar novamente.",
                    false);
            case "131047" -> new Falha(
                    "TEMPLATE",
                    "A janela de atendimento de 24 horas terminou.",
                    "Use uma mensagem modelo aprovada; não solicite a repetição deste envio.",
                    false);
            case "368", "131031" -> new Falha(
                    "INTEGRACAO",
                    "A conta WhatsApp Business está restrita ou há dados da conta que não foram verificados.",
                    "Verifique o estado da conta e os dados de segurança, como o PIN, e resolva a restrição antes de enviar.",
                    false);
            case "131048" -> new Falha(
                    "INTEGRACAO",
                    "O número comercial atingiu uma restrição de envio, possivelmente relacionada à qualidade das mensagens.",
                    "Verifique a qualidade e os limites do número no WhatsApp Manager antes de enviar novamente.",
                    false);
            case "131049" -> new Falha(
                    "DESTINATARIO",
                    "A Meta reteve a mensagem para preservar uma experiência saudável de mensagens.",
                    "Aguarde; se houver suspeita de limite de mensagens de marketing, espere ao menos 24 horas. Uma nova tentativa não garante entrega.",
                    false);
            case "131050" -> new Falha(
                    "DESTINATARIO",
                    "O destinatário optou por não receber mensagens de marketing da empresa.",
                    "Não envie novas mensagens de marketing a este destinatário.",
                    false);
            case "131056" -> new Falha(
                    "INTEGRACAO",
                    "Foram enviadas mensagens demais do número comercial para este destinatário em pouco tempo.",
                    "Aguarde antes de tentar novamente para este destinatário.",
                    false);
            case "131005", "0", "3", "10", "190", "200" -> new Falha(
                    "INTEGRACAO",
                    "A Meta recusou a autenticação ou a permissão da solicitação.",
                    "Verifique se o token está válido e se a aplicação tem as permissões necessárias.",
                    false);
            case "131045", "133010" -> new Falha(
                    "CONFIGURACAO",
                    "O número comercial não está registrado corretamente na plataforma.",
                    "Verifique e conclua o registro do número antes de enviar.",
                    false);
            case "131037" -> new Falha(
                    "CONFIGURACAO",
                    "O nome de exibição do número comercial ainda não foi aprovado.",
                    "Solicite a aprovação do nome de exibição antes de enviar.",
                    false);
            case "132000" -> new Falha(
                    "TEMPLATE",
                    "A quantidade de variáveis não corresponde ao modelo.",
                    "Ajuste os valores enviados para corresponder às variáveis do modelo aprovado.",
                    false);
            case "132012" -> new Falha(
                    "TEMPLATE",
                    "Os valores das variáveis não seguem o formato definido no modelo.",
                    "Corrija o formato dos parâmetros conforme o modelo aprovado.",
                    false);
            case "132001" -> new Falha(
                    "TEMPLATE",
                    "O modelo não existe no idioma solicitado ou não foi aprovado.",
                    "Confirme o nome, o idioma e a aprovação do modelo.",
                    false);
            case "132005" -> new Falha(
                    "TEMPLATE",
                    "O texto traduzido do modelo é longo demais.",
                    "Revise a tradução e o estado do modelo no WhatsApp Manager.",
                    false);
            case "132007" -> new Falha(
                    "TEMPLATE",
                    "O conteúdo do modelo viola uma política do WhatsApp.",
                    "Revise o modelo e use conteúdo que atenda às políticas do WhatsApp.",
                    false);
            case "132015" -> new Falha(
                    "TEMPLATE",
                    "O modelo foi pausado por baixa qualidade.",
                    "Melhore o modelo e aguarde a aprovação antes de enviar novamente.",
                    false);
            case "132016" -> new Falha(
                    "TEMPLATE",
                    "O modelo foi desativado permanentemente após pausas por baixa qualidade.",
                    "Crie um novo modelo com conteúdo diferente.",
                    false);
            default -> DESCONHECIDA;
        };
    }

    static StatusPrimeiroEnvio status(String tipo) {
        return switch (tipo) {
            case "ENVIADO" -> StatusPrimeiroEnvio.ENVIADO;
            case "ENTREGUE" -> StatusPrimeiroEnvio.ENTREGUE;
            case "LIDO" -> StatusPrimeiroEnvio.LIDO;
            case "FALHA" -> StatusPrimeiroEnvio.FALHA;
            default -> throw new IllegalArgumentException("Tipo não aplicável à tentativa de envio.");
        };
    }

    private record Falha(String categoria, String motivo, String orientacao, boolean permiteReenvio) {
    }
}
