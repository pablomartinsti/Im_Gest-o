package br.com.igrejabatistaimagem.consolidacao.service;

import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;

import br.com.igrejabatistaimagem.consolidacao.exception.TelefoneInvalidoException;

@Component
public class NormalizadorTelefone {

    private static final PhoneNumberUtil TELEFONES = PhoneNumberUtil.getInstance();
    private static final Pattern CARACTERES_TELEFONE = Pattern.compile("\\+?[0-9().\\s-]+");
    private static final String REGIAO_PADRAO = "BR";

    public String normalizar(String telefone) {
        if (telefone == null || !CARACTERES_TELEFONE.matcher(telefone.strip()).matches()) {
            throw new TelefoneInvalidoException();
        }

        try {
            var numero = TELEFONES.parse(telefone, REGIAO_PADRAO);
            if (!TELEFONES.isValidNumber(numero)) {
                throw new TelefoneInvalidoException();
            }
            return TELEFONES.format(numero, PhoneNumberFormat.E164);
        } catch (NumberParseException exception) {
            throw new TelefoneInvalidoException();
        }
    }
}
