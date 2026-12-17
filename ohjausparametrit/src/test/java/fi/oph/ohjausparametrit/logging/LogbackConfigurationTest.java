package fi.oph.ohjausparametrit.logging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.status.Status;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.MDC;
import tools.jackson.databind.json.JsonMapper;

/**
 * Varmistaa, että palvelun asennettava lokituskonfiguraatio
 * (oph-configuration/logback.xml.template) latautuu ilman virheitä ja että sovellusloki
 * kirjoitetaan JSON-muodossa, yksi olio per rivi.
 */
class LogbackConfigurationTest {

  private static final JsonMapper mapper = JsonMapper.builder().build();

  /**
   * Konfiguraatio sellaisena kuin se asennetaan: Jinja-pohjan raw-merkinnät poistettuna.
   * Lokihakemistoksi vaihdetaan testin väliaikaishakemisto.
   */
  private static String renderTemplate(Path logDir) throws Exception {
    try (InputStream template =
        LogbackConfigurationTest.class
            .getClassLoader()
            .getResourceAsStream("oph-configuration/logback.xml.template")) {
      assertNotNull(template, "logback.xml.template ei löytynyt classpathilta");
      String rendered =
          new String(template.readAllBytes(), StandardCharsets.UTF_8)
              .replace("{% raw %}", "")
              .replace("{% endraw %}", "")
              .replace("${user.home}/logs", logDir.toString());
      assertFalse(
          rendered.contains("{%") || rendered.contains("{{"),
          "Pohjassa on Jinja-lausekkeita, joita testi ei käsittele");
      return rendered;
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> parse(String line) {
    return mapper.readValue(line, Map.class);
  }

  @Test
  void applicationLogIsWrittenAsJsonLines(@TempDir Path logDir) throws Exception {
    LoggerContext context = new LoggerContext();
    // Sama lokituskonteksti (MDC) kuin sovelluksen käyttämällä SLF4J:llä.
    context.setMDCAdapter(MDC.getMDCAdapter());
    try {
      JoranConfigurator configurator = new JoranConfigurator();
      configurator.setContext(context);
      configurator.doConfigure(
          new ByteArrayInputStream(renderTemplate(logDir).getBytes(StandardCharsets.UTF_8)));
      List<String> errors =
          context.getStatusManager().getCopyOfStatusList().stream()
              .filter(status -> status.getLevel() == Status.ERROR)
              .map(status -> status.getMessage() + " " + status.getThrowable())
              .toList();
      assertTrue(errors.isEmpty(), "Logback-konfiguraatiossa virheitä: " + errors);

      Logger logger = context.getLogger("fi.oph.ohjausparametrit.service.common.ParameterService");
      MDC.put("avain", "arvo");
      try {
        logger.info("Haetaan parametrit");
      } finally {
        MDC.remove("avain");
      }
      logger.error(
          "Tapahtui virhe", new IllegalStateException("boom", new RuntimeException("juurisyy")));
      context.getLogger("fi.oph.ohjausparametrit.audit.AuditHelper").info("{\"audit\":true}");
    } finally {
      // Sulkee lokitiedostot.
      context.stop();
    }

    List<String> lines = Files.readAllLines(logDir.resolve("oph-ohjausparametrit.log"));
    assertEquals(2, lines.size(), "Sovelluslokin rivit: " + lines);

    Map<String, Object> info = parse(lines.get(0));
    String time = (String) info.get("time");
    assertTrue(
        time.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{3}Z"), "time: " + time);
    assertEquals("INFO", info.get("level"));
    assertEquals("fi.oph.ohjausparametrit.service.common.ParameterService", info.get("logger"));
    assertEquals(Thread.currentThread().getName(), info.get("thread"));
    assertEquals("Haetaan parametrit", info.get("message"));
    // Lokituskontekstin kentät kirjoitetaan juuritasolle.
    assertEquals("arvo", info.get("avain"));
    assertFalse(info.containsKey("stack_trace"), "stack_trace ei saa olla mukana ilman poikkeusta");

    Map<String, Object> error = parse(lines.get(1));
    assertEquals("ERROR", error.get("level"));
    assertEquals("Tapahtui virhe", error.get("message"));
    assertFalse(error.containsKey("avain"));
    @SuppressWarnings("unchecked")
    List<String> stackTrace = (List<String>) error.get("stack_trace");
    assertEquals("java.lang.RuntimeException: juurisyy", stackTrace.get(0));
    assertTrue(
        stackTrace.contains("Wrapped by: java.lang.IllegalStateException: boom"),
        "Käärivää poikkeusta ei löytynyt: " + stackTrace);

    // Audit-lokin muoto ei muutu: rivi on viesti sellaisenaan.
    assertEquals(
        List.of("{\"audit\":true}"),
        Files.readAllLines(logDir.resolve("auditlog_ohjausparametrit.log")));
  }
}
