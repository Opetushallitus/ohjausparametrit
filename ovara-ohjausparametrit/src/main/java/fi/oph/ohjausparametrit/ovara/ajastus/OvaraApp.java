package fi.oph.ohjausparametrit.ovara.ajastus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.Banner;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(
    scanBasePackages = {
      "fi.oph.ohjausparametrit.audit",
      "fi.oph.ohjausparametrit.service.common",
      "fi.oph.ohjausparametrit.service.ovara",
      "fi.oph.ohjausparametrit.configurations.properties",
      "fi.oph.ohjausparametrit.ovara.ajastus",
    })
public class OvaraApp implements CommandLineRunner {
  final SiirtotiedostoAjastusService siirtotiedostoAjastusService;

  private static final Logger logger = LoggerFactory.getLogger(OvaraApp.class);

  /**
   * Lokituskontekstin kenttä ja arvo, joilla onnistuneen ajon valmistumisrivi tunnistetaan
   * CloudWatchin lokimetriikassa (cloud-base: ovara-metrics-stack).
   */
  static final String LOG_METRICS_OPERATION_KEY = "logMetricsOperation";

  static final String LOG_METRICS_OPERATION = "OVARASIIRTOTIEDOSTOT";

  public OvaraApp(SiirtotiedostoAjastusService siirtotiedostoAjastusService) {
    this.siirtotiedostoAjastusService = siirtotiedostoAjastusService;
  }

  public static void main(String[] args) {
    logger.info("Starting spring application!");
    int exitCode = 0;
    try {
      SpringApplication app = new SpringApplication(OvaraApp.class);
      // Lokit kirjoitetaan stdoutiin JSON-muodossa (logback.xml), joten tekstimuotoinen banneri
      // jätetään pois.
      app.setBannerMode(Banner.Mode.OFF);
      app.run(args);
    } catch (Throwable t) {
      // Spring Boot on jo lokittanut käynnistyksen tai ajon kaatumisen ERROR-tasolla. Poikkeusta ei
      // päästetä eteenpäin, koska JVM tulostaisi sen stderriin tekstimuodossa.
      exitCode = 1;
    }
    System.exit(exitCode);
  }

  @Override
  public void run(String... args) {
    try {
      logger.info("Kutsutaan siirtotiedostoServiceä");
      boolean onnistui = siirtotiedostoAjastusService.createNextSiirtotiedosto();
      if (onnistui) {
        logOperationCompleted(logger);
      }
    } catch (Exception e) {
      logger.error("Tapahtui virhe:", e);
      throw e;
    }
  }

  /**
   * Lokittaa onnistuneen ajon valmistumisrivin. Rivin lokituskontekstissa on kenttä
   * logMetricsOperation, jonka perusteella CloudWatchin lokimetriikka laskee valmistuneet ajot.
   */
  static void logOperationCompleted(Logger log) {
    try (MDC.MDCCloseable ignored =
        MDC.putCloseable(LOG_METRICS_OPERATION_KEY, LOG_METRICS_OPERATION)) {
      log.info("Operaatio {} valmis", LOG_METRICS_OPERATION);
    }
  }
}
