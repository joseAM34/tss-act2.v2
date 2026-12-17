package bo.edu.umss.mercado.importing;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** CP-C4-38: los datos de contacto de las plantillas y del Excel de Forms se reconocen para comparar. */
class ImportCoincidencesTest {
    @Test void recognizesContactColumnsOfTheOfficialTemplateAndFormsExport() {
        assertThat(ImportCoincidences.kind("email_contacto", "Email de contacto:")).isEqualTo("Correo electrónico");
        assertThat(ImportCoincidences.kind("Email de contacto:", "")).isEqualTo("Correo electrónico");
        assertThat(ImportCoincidences.kind("telefono_contacto", "Número telefónico de contacto:\nDE PREFERENCIA CON ACCESO A WHATASAPP")).isEqualTo("Teléfono");
        assertThat(ImportCoincidences.kind("linkedin_contacto", "LINK de LinkedIn")).isEqualTo("LinkedIn");
        assertThat(ImportCoincidences.kind("Puntos: Email de contacto:", "")).isNull();
        assertThat(ImportCoincidences.kind("Comentarios: Email de contacto:", "")).isNull();
        assertThat(ImportCoincidences.kind("interes_red_contactos", "¿Le interesaría formar parte una red de contactos?")).isNull();
    }
    @Test void normalizesContactValuesAndIgnoresPlaceholders() {
        assertThat(ImportCoincidences.signalValue("Correo electrónico", "anonymous")).isNull();
        assertThat(ImportCoincidences.signalValue("Correo electrónico", " Ana@Example.com ")).isEqualTo("ana@example.com");
        assertThat(ImportCoincidences.signalValue("Teléfono", "+591 712-34567")).isEqualTo(ImportCoincidences.signalValue("Teléfono", "71234567"));
        assertThat(ImportCoincidences.signalValue("Teléfono", "0")).isNull();
        assertThat(ImportCoincidences.signalValue("LinkedIn", "https://www.linkedin.com/in/ana-perez/?trk=x"))
                .isEqualTo(ImportCoincidences.signalValue("LinkedIn", "linkedin.com/in/ana-perez"));
    }
}
