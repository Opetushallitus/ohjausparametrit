package fi.oph.ohjausparametrit.ovara.ajastus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import fi.oph.ohjausparametrit.configurations.properties.SiirtotiedostoProperties;
import fi.oph.ohjausparametrit.model.JSONParameter;
import fi.oph.ohjausparametrit.service.common.ParameterService;
import fi.oph.ohjausparametrit.service.ovara.SiirtotiedostoService;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** Ajon tulos ratkaisee, lokittaako OvaraApp valmistumisrivin. */
@ExtendWith(MockitoExtension.class)
class SiirtotiedostoAjastusServiceTest {

  @Mock private SiirtotiedostoProsessiRepository siirtotiedostoProsessiRepository;
  @Mock private SiirtotiedostoService siirtotiedostoService;
  @Mock private ParameterService parameterService;
  @Mock private SiirtotiedostoProperties siirtotiedostoProperties;

  private SiirtotiedostoAjastusService service;

  @BeforeEach
  void setUp() {
    service =
        new SiirtotiedostoAjastusService(
            siirtotiedostoProsessiRepository,
            siirtotiedostoService,
            parameterService,
            siirtotiedostoProperties);
    OffsetDateTime now = OffsetDateTime.now();
    when(siirtotiedostoProsessiRepository.findLatestSuccessful())
        .thenReturn(
            new SiirtotiedostoProsessi(
                "edellinen", now.minusHours(2), now.minusHours(1), now, now, null, true, ""));
    when(siirtotiedostoProperties.getMaxItemcountInFile()).thenReturn(100);
    // Ensimmäisellä sivulla on yksi muuttunut parametri, seuraava sivu on tyhjä.
    when(parameterService.getPartitionByModifyDatetime(any(), any(), anyInt(), eq(0)))
        .thenReturn(List.of(new JSONParameter()));
  }

  private SiirtotiedostoProsessi lastSavedProcess() {
    ArgumentCaptor<SiirtotiedostoProsessi> captor =
        ArgumentCaptor.forClass(SiirtotiedostoProsessi.class);
    verify(siirtotiedostoProsessiRepository, times(2)).save(captor.capture());
    return captor.getValue();
  }

  @Test
  void returnsTrueWhenSiirtotiedostotWereCreated() {
    when(siirtotiedostoService.createSiirtotiedosto(anyList(), anyString(), anyInt()))
        .thenReturn("tiedosto");

    assertTrue(service.createNextSiirtotiedosto());

    assertEquals(Boolean.TRUE, lastSavedProcess().getSuccess());
  }

  @Test
  void returnsFalseWhenCreatingSiirtotiedostotFailed() {
    when(siirtotiedostoService.createSiirtotiedosto(anyList(), anyString(), anyInt()))
        .thenThrow(new RuntimeException("S3 ei vastaa"));

    assertFalse(service.createNextSiirtotiedosto());

    SiirtotiedostoProsessi saved = lastSavedProcess();
    assertEquals(Boolean.FALSE, saved.getSuccess());
    assertEquals("S3 ei vastaa", saved.getErrorMessage());
  }
}
