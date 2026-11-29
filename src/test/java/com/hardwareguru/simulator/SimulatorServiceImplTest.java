package com.hardwareguru.simulator.service;

import com.hardwareguru.simulator.grpc.*;
import com.hardwareguru.simulator.model.Simulacion;
import com.hardwareguru.simulator.repository.SimulacionRepository;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SimulatorServiceImplTest {

    @Mock
    private SimulacionRepository simulacionRepository;

    @InjectMocks
    private SimulatorServiceImpl simulatorService;

    // ==================== simularRendimiento ====================

    @Test
    void simularRendimiento_optimo_noGuardaEnBdAunqueHayaUserId() {
        SimulacionRequest req = SimulacionRequest.newBuilder()
                .setUserId("3")
                .setCpuTdpWatts(65)
                .setGpuTdpWatts(180)
                .setCpuBenchmarkScore(30000)
                .setGpuBenchmarkScore(30000)
                .setPsuWatts(750)
                .setResolucion("1080p")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<SimulacionResponse> observer = mock(StreamObserver.class);

        simulatorService.simularRendimiento(req, observer);

        ArgumentCaptor<SimulacionResponse> captor = ArgumentCaptor.forClass(SimulacionResponse.class);
        verify(observer).onNext(captor.capture());
        verify(observer).onCompleted();
        verify(simulacionRepository, never()).save(any(Simulacion.class));

        SimulacionResponse res = captor.getValue();
        assertEquals(295, res.getConsumoTotalWatts()); // 65 + 180 + 50
        assertEquals(0, res.getCuelloBotellaPorcentaje());
        assertEquals("Óptimo", res.getEstado());
    }

    @Test
    void simularRendimiento_riesgoCritico_cuandoSupera85PorcientoPsu() {
        SimulacionRequest req = SimulacionRequest.newBuilder()
                .setUserId("0") // No debe guardar en BD
                .setCpuTdpWatts(170)
                .setGpuTdpWatts(300)
                .setCpuBenchmarkScore(30000)
                .setGpuBenchmarkScore(30000)
                .setPsuWatts(500) // 520W > 425W (85%)
                .setResolucion("1440p")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<SimulacionResponse> observer = mock(StreamObserver.class);

        simulatorService.simularRendimiento(req, observer);

        ArgumentCaptor<SimulacionResponse> captor = ArgumentCaptor.forClass(SimulacionResponse.class);
        verify(observer).onNext(captor.capture());
        verify(simulacionRepository, never()).save(any());

        assertEquals(520, captor.getValue().getConsumoTotalWatts());
        assertEquals("Riesgo Crítico", captor.getValue().getEstado());
    }

    @Test
    void simularRendimiento_desbalanceadoPorCpu() {
        SimulacionRequest req = SimulacionRequest.newBuilder()
                .setCpuTdpWatts(65)
                .setGpuTdpWatts(200)
                .setCpuBenchmarkScore(10000)
                .setGpuBenchmarkScore(25000) // ratio = 0.4 -> 60% cuello CPU
                .setPsuWatts(750)
                .setResolucion("1080p")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<SimulacionResponse> observer = mock(StreamObserver.class);

        simulatorService.simularRendimiento(req, observer);

        ArgumentCaptor<SimulacionResponse> captor = ArgumentCaptor.forClass(SimulacionResponse.class);
        verify(observer).onNext(captor.capture());

        assertEquals("Desbalanceado", captor.getValue().getEstado());
        assertEquals(60, captor.getValue().getCuelloBotellaPorcentaje());
        assertTrue(captor.getValue().getMotivo().contains("CPU"));
    }

    @Test
    void simularRendimiento_desbalanceadoPorGpu() {
        SimulacionRequest req = SimulacionRequest.newBuilder()
                .setCpuTdpWatts(125)
                .setGpuTdpWatts(120)
                .setCpuBenchmarkScore(40000)
                .setGpuBenchmarkScore(20000) // ratio = 2.0 -> 50% cuello GPU
                .setPsuWatts(750)
                .setResolucion("1440p")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<SimulacionResponse> observer = mock(StreamObserver.class);

        simulatorService.simularRendimiento(req, observer);

        ArgumentCaptor<SimulacionResponse> captor = ArgumentCaptor.forClass(SimulacionResponse.class);
        verify(observer).onNext(captor.capture());

        assertEquals("Desbalanceado", captor.getValue().getEstado());
        assertEquals(50, captor.getValue().getCuelloBotellaPorcentaje());
        assertTrue(captor.getValue().getMotivo().contains("GPU"));
    }

    @Test
    void simularRendimiento_retornaInvalidArgument_siDatosSonInvalidos() {
        SimulacionRequest req = SimulacionRequest.newBuilder()
                .setCpuBenchmarkScore(0)
                .setGpuBenchmarkScore(10000)
                .setPsuWatts(650)
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<SimulacionResponse> observer = mock(StreamObserver.class);

        simulatorService.simularRendimiento(req, observer);

        ArgumentCaptor<Throwable> errCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(errCaptor.capture());
        assertEquals(Status.Code.INVALID_ARGUMENT,
                ((StatusRuntimeException) errCaptor.getValue()).getStatus().getCode());
    }

    // ==================== guardarBuild ====================

    @Test
    void guardarBuild_exitoso() {
        Simulacion saved = new Simulacion();
        saved.setId(42L);
        saved.setUserId("3");
        when(simulacionRepository.save(any(Simulacion.class))).thenReturn(saved);

        GuardarBuildRequest req = GuardarBuildRequest.newBuilder()
                .setUserId("3")
                .setNombreBuild("Mi PC Gamer")
                .setCpuId("cpu-1")
                .setGpuId("gpu-1")
                .setResolucion("1440p")
                .setConsumoTotalWatts(350)
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<GuardarBuildResponse> observer = mock(StreamObserver.class);

        simulatorService.guardarBuild(req, observer);

        ArgumentCaptor<GuardarBuildResponse> captor = ArgumentCaptor.forClass(GuardarBuildResponse.class);
        verify(observer).onNext(captor.capture());
        verify(observer).onCompleted();

        assertTrue(captor.getValue().getSuccess());
        assertEquals("42", captor.getValue().getBuildId());
    }

    @Test
    void guardarBuild_sinUserId_retornaInvalidArgument() {
        GuardarBuildRequest req = GuardarBuildRequest.newBuilder().setUserId("").build();

        @SuppressWarnings("unchecked")
        StreamObserver<GuardarBuildResponse> observer = mock(StreamObserver.class);

        simulatorService.guardarBuild(req, observer);

        ArgumentCaptor<Throwable> errCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(errCaptor.capture());
        assertEquals(Status.Code.INVALID_ARGUMENT,
                ((StatusRuntimeException) errCaptor.getValue()).getStatus().getCode());
    }

    // ==================== listarBuilds ====================

    @Test
    void listarBuilds_exitoso() {
        Simulacion b = new Simulacion();
        b.setId(10L);
        b.setUserId("3");
        b.setNombreBuild("Build 1");
        b.setResolucion("1080p");
        b.setConsumoTotalEstimado(300);
        b.setEstadoRiesgo("Óptimo");

        when(simulacionRepository.findByUserId("3")).thenReturn(List.of(b));

        ListarBuildsRequest req = ListarBuildsRequest.newBuilder().setUserId("3").build();

        @SuppressWarnings("unchecked")
        StreamObserver<ListarBuildsResponse> observer = mock(StreamObserver.class);

        simulatorService.listarBuilds(req, observer);

        ArgumentCaptor<ListarBuildsResponse> captor = ArgumentCaptor.forClass(ListarBuildsResponse.class);
        verify(observer).onNext(captor.capture());
        verify(observer).onCompleted();

        assertEquals(1, captor.getValue().getBuildsCount());
        assertEquals("Build 1", captor.getValue().getBuilds(0).getNombreBuild());
    }

    // ==================== eliminarBuild ====================

    @Test
    void eliminarBuild_exitoso() {
        Simulacion b = new Simulacion();
        b.setId(10L);
        b.setUserId("3");
        when(simulacionRepository.findById(10L)).thenReturn(Optional.of(b));

        EliminarBuildRequest req = EliminarBuildRequest.newBuilder()
                .setBuildId("10")
                .setUserId("3")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<EliminarBuildResponse> observer = mock(StreamObserver.class);

        simulatorService.eliminarBuild(req, observer);

        verify(simulacionRepository).deleteById(10L);
        ArgumentCaptor<EliminarBuildResponse> captor = ArgumentCaptor.forClass(EliminarBuildResponse.class);
        verify(observer).onNext(captor.capture());
        assertTrue(captor.getValue().getSuccess());
    }

    @Test
    void eliminarBuild_otroUsuario_retornaPermissionDenied() {
        Simulacion b = new Simulacion();
        b.setId(10L);
        b.setUserId("3");
        when(simulacionRepository.findById(10L)).thenReturn(Optional.of(b));

        EliminarBuildRequest req = EliminarBuildRequest.newBuilder()
                .setBuildId("10")
                .setUserId("999")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<EliminarBuildResponse> observer = mock(StreamObserver.class);

        simulatorService.eliminarBuild(req, observer);

        verify(simulacionRepository, never()).deleteById(any());
        ArgumentCaptor<Throwable> errCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(errCaptor.capture());
        assertEquals(Status.Code.PERMISSION_DENIED,
                ((StatusRuntimeException) errCaptor.getValue()).getStatus().getCode());
    }

    @Test
    void eliminarBuild_noExiste_retornaNotFound() {
        when(simulacionRepository.findById(99L)).thenReturn(Optional.empty());

        EliminarBuildRequest req = EliminarBuildRequest.newBuilder()
                .setBuildId("99")
                .setUserId("3")
                .build();

        @SuppressWarnings("unchecked")
        StreamObserver<EliminarBuildResponse> observer = mock(StreamObserver.class);

        simulatorService.eliminarBuild(req, observer);

        ArgumentCaptor<Throwable> errCaptor = ArgumentCaptor.forClass(Throwable.class);
        verify(observer).onError(errCaptor.capture());
        assertEquals(Status.Code.NOT_FOUND,
                ((StatusRuntimeException) errCaptor.getValue()).getStatus().getCode());
    }
}