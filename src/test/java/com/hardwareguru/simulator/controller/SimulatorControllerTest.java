package com.hardwareguru.simulator.controller;

import com.hardwareguru.simulator.dto.GuardarBuildRequest;
import com.hardwareguru.simulator.dto.SimulacionRestRequest;
import com.hardwareguru.simulator.model.Simulacion;
import com.hardwareguru.simulator.repository.SimulacionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SimulatorControllerTest {

    @Mock
    private SimulacionRepository simulacionRepository;

    @InjectMocks
    private SimulatorController simulatorController;

    @Test
    void calcularRendimientoREST_optimo() {
        SimulacionRestRequest req = new SimulacionRestRequest();
        req.setUserId("3");
        req.setCpuTdpWatts(65);
        req.setGpuTdpWatts(180);
        req.setCpuBenchmarkScore(30000);
        req.setGpuBenchmarkScore(30000);
        req.setPsuWatts(750);
        req.setResolucion("1080p");

        var res = simulatorController.calcularRendimientoREST(req);
        assertNotNull(res);
        verify(simulacionRepository, never()).save(any(Simulacion.class));
    }

    @Test
    void calcularRendimientoREST_riesgoCritico() {
        SimulacionRestRequest req = new SimulacionRestRequest();
        req.setUserId("0");
        req.setCpuTdpWatts(170);
        req.setGpuTdpWatts(300);
        req.setCpuBenchmarkScore(30000);
        req.setGpuBenchmarkScore(30000);
        req.setPsuWatts(500);
        req.setResolucion("1440p");

        var res = simulatorController.calcularRendimientoREST(req);
        assertNotNull(res);
    }

    @Test
    void calcularRendimientoREST_desbalanceadoCpuYgpu() {
        SimulacionRestRequest reqCpu = new SimulacionRestRequest();
        reqCpu.setCpuTdpWatts(65);
        reqCpu.setGpuTdpWatts(200);
        reqCpu.setCpuBenchmarkScore(10000);
        reqCpu.setGpuBenchmarkScore(25000);
        reqCpu.setPsuWatts(750);
        reqCpu.setResolucion("1080p");
        assertNotNull(simulatorController.calcularRendimientoREST(reqCpu));

        SimulacionRestRequest reqGpu = new SimulacionRestRequest();
        reqGpu.setCpuTdpWatts(125);
        reqGpu.setGpuTdpWatts(120);
        reqGpu.setCpuBenchmarkScore(40000);
        reqGpu.setGpuBenchmarkScore(20000);
        reqGpu.setPsuWatts(750);
        reqGpu.setResolucion("1440p");
        assertNotNull(simulatorController.calcularRendimientoREST(reqGpu));
    }

    @Test
    void guardarBuild_exitoso() {
        Simulacion saved = new Simulacion();
        saved.setId(1L);
        when(simulacionRepository.save(any(Simulacion.class))).thenReturn(saved);

        GuardarBuildRequest req = new GuardarBuildRequest();
        req.setUserId("3");
        req.setNombreBuild("PC Gamer");
        req.setCpuNombre("Ryzen 5 9600X");
        req.setPlacaMadreNombre("B650");
        req.setRamNombre("DDR5 32GB");
        req.setGpuNombre("RTX 5060 Ti");
        req.setFuenteNombre("750W");
        req.setCpuTdpWatts(65);
        req.setGpuTdpWatts(180);
        req.setPsuWatts(750);
        req.setResolucion("1440p");
        req.setConsumoTotalEstimado(295);
        req.setCuelloBotellaPorcentaje(0);
        req.setEstadoRiesgo("Óptimo");

        var res = simulatorController.guardarBuild("3", req);
        assertNotNull(res);
        verify(simulacionRepository, times(1)).save(any(Simulacion.class));
    }

    @Test
    void obtenerBuildsPorUsuario_exitoso() {
        when(simulacionRepository.findByUserId("3")).thenReturn(List.of(new Simulacion()));

        var res = simulatorController.obtenerBuildsPorUsuario("3");
        assertNotNull(res);
        verify(simulacionRepository, times(1)).findByUserId("3");
    }

    @Test
    void eliminarBuild_exitoso() {
        simulatorController.eliminarBuild(1L);
        verify(simulacionRepository, times(1)).deleteById(1L);
    }
}