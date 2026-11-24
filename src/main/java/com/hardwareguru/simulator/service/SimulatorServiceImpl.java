package com.hardwareguru.simulator.service;

import com.hardwareguru.simulator.grpc.BuildDetalle;
import com.hardwareguru.simulator.grpc.EliminarBuildRequest;
import com.hardwareguru.simulator.grpc.EliminarBuildResponse;
import com.hardwareguru.simulator.grpc.GuardarBuildRequest;
import com.hardwareguru.simulator.grpc.GuardarBuildResponse;
import com.hardwareguru.simulator.grpc.ListarBuildsRequest;
import com.hardwareguru.simulator.grpc.ListarBuildsResponse;
import com.hardwareguru.simulator.grpc.SimulacionRequest;
import com.hardwareguru.simulator.grpc.SimulacionResponse;
import com.hardwareguru.simulator.grpc.SimulatorServiceGrpc;
import com.hardwareguru.simulator.model.Simulacion;
import com.hardwareguru.simulator.repository.SimulacionRepository;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Optional;

@GrpcService
public class SimulatorServiceImpl extends SimulatorServiceGrpc.SimulatorServiceImplBase {

    @Autowired
    private SimulacionRepository simulacionRepository;

    @Override
    public void simularRendimiento(SimulacionRequest request, StreamObserver<SimulacionResponse> responseObserver) {
        String userId = request.getUserId();
        int cpuWatts = request.getCpuTdpWatts();
        int gpuWatts = request.getGpuTdpWatts();
        int cpuScore = request.getCpuBenchmarkScore();
        int gpuScore = request.getGpuBenchmarkScore();
        int psuWatts = request.getPsuWatts();
        String resolucion = (request.getResolucion() == null || request.getResolucion().isBlank())
                ? "1080p"
                : request.getResolucion().trim();

        // Validaciones defensivas (evita división por 0 y valores negativos)
        if (cpuScore <= 0 || gpuScore <= 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("Los puntajes de benchmark de CPU y GPU deben ser mayores a 0.")
                    .asRuntimeException());
            return;
        }
        if (psuWatts <= 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("La potencia de la fuente (psu_watts) debe ser mayor a 0.")
                    .asRuntimeException());
            return;
        }
        if (cpuWatts < 0 || gpuWatts < 0) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("El TDP de CPU y GPU no puede ser negativo.")
                    .asRuntimeException());
            return;
        }

        // Lógica matemática
        int consumoTotal = cpuWatts + gpuWatts + 50;

        double ratio = (double) cpuScore / gpuScore;
        int cuelloBotella = 0;
        String componenteCulpable = "";

        double limiteInferior = "1080p".equalsIgnoreCase(resolucion) ? 0.75 : 0.85;
        double limiteSuperior = "1080p".equalsIgnoreCase(resolucion) ? 1.25 : 1.15;

        if (ratio < limiteInferior) {
            cuelloBotella = (int) Math.round((1 - ratio) * 100);
            componenteCulpable = "CPU";
        } else if (ratio > limiteSuperior) {
            cuelloBotella = (int) Math.round((1 - (1 / ratio)) * 100);
            componenteCulpable = "GPU";
        }

        if (cuelloBotella > 100) cuelloBotella = 100;

        String estado = "Óptimo";
        String motivo = "Tu sistema está perfectamente balanceado.";

        if (consumoTotal > (psuWatts * 0.85)) {
            estado = "Riesgo Crítico";
            motivo = "El consumo estimado (" + consumoTotal + "W) excede el margen seguro del 85% de tu fuente (" + psuWatts + "W). ¡Peligro de apagones!";
        } else if (cuelloBotella > 15) {
            estado = "Desbalanceado";
            motivo = "Tienes un cuello de botella del " + cuelloBotella + "% causado por tu " + componenteCulpable + ". No aprovecharás el 100% de tu hardware en " + resolucion + ".";
        }

        // Persistencia opcional si viene userId válido
        if (userId != null && !userId.isBlank() && !userId.equals("0")) {
            try {
                Simulacion nuevaBuild = new Simulacion();
                nuevaBuild.setUserId(userId);
                nuevaBuild.setCpuTdpWatts(cpuWatts);
                nuevaBuild.setGpuTdpWatts(gpuWatts);
                nuevaBuild.setPsuWatts(psuWatts);
                nuevaBuild.setResolucion(resolucion);
                nuevaBuild.setConsumoTotalEstimado(consumoTotal);
                nuevaBuild.setCuelloBotellaPorcentaje(cuelloBotella);
                nuevaBuild.setEstadoRiesgo(estado);

                simulacionRepository.save(nuevaBuild);
                System.out.println("✅ [gRPC] Simulación guardada en BD para el usuario: " + userId);
            } catch (Exception e) {
                System.err.println("❌ [gRPC] Error al guardar simulación en BD: " + e.getMessage());
            }
        }

        SimulacionResponse response = SimulacionResponse.newBuilder()
                .setConsumoTotalWatts(consumoTotal)
                .setCuelloBotellaPorcentaje(cuelloBotella)
                .setEstado(estado)
                .setMotivo(motivo)
                .build();

        responseObserver.onNext(response);
        responseObserver.onCompleted();
    }

    @Override
    public void guardarBuild(GuardarBuildRequest request, StreamObserver<GuardarBuildResponse> responseObserver) {
        String userId = request.getUserId();
        if (userId == null || userId.isBlank() || userId.equals("0")) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("El user_id es obligatorio para guardar una build.")
                    .asRuntimeException());
            return;
        }

        try {
            Simulacion build = new Simulacion();
            build.setUserId(userId.trim());
            build.setNombreBuild(request.getNombreBuild().isBlank() ? "Mi Build" : request.getNombreBuild().trim());
            build.setCpuId(emptyToNull(request.getCpuId()));
            build.setGpuId(emptyToNull(request.getGpuId()));
            build.setMotherboardId(emptyToNull(request.getMotherboardId()));
            build.setRamId(emptyToNull(request.getRamId()));
            build.setPsuId(emptyToNull(request.getPsuId()));
            build.setCpuNombre(emptyToNull(request.getCpuNombre()));
            build.setPlacaMadreNombre(emptyToNull(request.getPlacaMadreNombre()));
            build.setRamNombre(emptyToNull(request.getRamNombre()));
            build.setGpuNombre(emptyToNull(request.getGpuNombre()));
            build.setFuenteNombre(emptyToNull(request.getFuenteNombre()));
            build.setCpuTdpWatts(request.getCpuTdpWatts());
            build.setGpuTdpWatts(request.getGpuTdpWatts());
            build.setPsuWatts(request.getPsuWatts());
            build.setResolucion(request.getResolucion().isBlank() ? "1080p" : request.getResolucion().trim());
            build.setConsumoTotalEstimado(request.getConsumoTotalWatts());
            build.setCuelloBotellaPorcentaje(request.getCuelloBotellaPorcentaje());
            build.setEstadoRiesgo(request.getEstadoRiesgo().isBlank() ? "Óptimo" : request.getEstadoRiesgo().trim());

            Simulacion guardada = simulacionRepository.save(build);
            System.out.println("✅ [gRPC] Build guardada con ID: " + guardada.getId() + " para usuario: " + userId);

            GuardarBuildResponse response = GuardarBuildResponse.newBuilder()
                    .setBuildId(String.valueOf(guardada.getId()))
                    .setSuccess(true)
                    .setMensaje("Build guardada correctamente")
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            System.err.println("❌ [gRPC] Error en guardarBuild: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Error interno al guardar la build: " + e.getMessage())
                    .asRuntimeException());
        }
    }

    @Override
    public void listarBuilds(ListarBuildsRequest request, StreamObserver<ListarBuildsResponse> responseObserver) {
        String userId = request.getUserId();
        if (userId == null || userId.isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("El user_id es obligatorio para listar builds.")
                    .asRuntimeException());
            return;
        }

        try {
            List<Simulacion> builds = simulacionRepository.findByUserId(userId.trim());
            ListarBuildsResponse.Builder responseBuilder = ListarBuildsResponse.newBuilder();

            for (Simulacion b : builds) {
                BuildDetalle detalle = BuildDetalle.newBuilder()
                        .setId(b.getId() != null ? String.valueOf(b.getId()) : "")
                        .setUserId(safeStr(b.getUserId()))
                        .setNombreBuild(safeStr(b.getNombreBuild()))
                        .setCpuId(safeStr(b.getCpuId()))
                        .setGpuId(safeStr(b.getGpuId()))
                        .setMotherboardId(safeStr(b.getMotherboardId()))
                        .setRamId(safeStr(b.getRamId()))
                        .setPsuId(safeStr(b.getPsuId()))
                        .setCpuNombre(safeStr(b.getCpuNombre()))
                        .setPlacaMadreNombre(safeStr(b.getPlacaMadreNombre()))
                        .setRamNombre(safeStr(b.getRamNombre()))
                        .setGpuNombre(safeStr(b.getGpuNombre()))
                        .setFuenteNombre(safeStr(b.getFuenteNombre()))
                        .setCpuTdpWatts(b.getCpuTdpWatts())
                        .setGpuTdpWatts(b.getGpuTdpWatts())
                        .setPsuWatts(b.getPsuWatts())
                        .setResolucion(safeStr(b.getResolucion()))
                        .setConsumoTotalWatts(b.getConsumoTotalEstimado())
                        .setCuelloBotellaPorcentaje(b.getCuelloBotellaPorcentaje())
                        .setEstadoRiesgo(safeStr(b.getEstadoRiesgo()))
                        .setFechaCreacion(b.getFechaCreacion() != null ? b.getFechaCreacion().toString() : "")
                        .build();

                responseBuilder.addBuilds(detalle);
            }

            responseObserver.onNext(responseBuilder.build());
            responseObserver.onCompleted();
        } catch (Exception e) {
            System.err.println("❌ [gRPC] Error en listarBuilds: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Error interno al listar builds: " + e.getMessage())
                    .asRuntimeException());
        }
    }

    @Override
    public void eliminarBuild(EliminarBuildRequest request, StreamObserver<EliminarBuildResponse> responseObserver) {
        if (request.getBuildId() == null || request.getBuildId().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("El build_id es obligatorio.")
                    .asRuntimeException());
            return;
        }

        Long id;
        try {
            id = Long.parseLong(request.getBuildId().trim());
        } catch (NumberFormatException e) {
            responseObserver.onError(Status.INVALID_ARGUMENT
                    .withDescription("El build_id debe ser numérico.")
                    .asRuntimeException());
            return;
        }

        try {
            Optional<Simulacion> buildOpt = simulacionRepository.findById(id);
            if (buildOpt.isEmpty()) {
                responseObserver.onError(Status.NOT_FOUND
                        .withDescription("Build no encontrada con ID: " + id)
                        .asRuntimeException());
                return;
            }

            String reqUserId = request.getUserId();
            if (reqUserId != null && !reqUserId.isBlank()
                    && !reqUserId.trim().equals(buildOpt.get().getUserId())) {
                responseObserver.onError(Status.PERMISSION_DENIED
                        .withDescription("No tienes permiso para eliminar esta build.")
                        .asRuntimeException());
                return;
            }

            simulacionRepository.deleteById(id);
            System.out.println("🗑️ [gRPC] Build eliminada con ID: " + id);

            EliminarBuildResponse response = EliminarBuildResponse.newBuilder()
                    .setSuccess(true)
                    .setMensaje("Build eliminada correctamente")
                    .build();

            responseObserver.onNext(response);
            responseObserver.onCompleted();
        } catch (Exception e) {
            System.err.println("❌ [gRPC] Error en eliminarBuild: " + e.getMessage());
            responseObserver.onError(Status.INTERNAL
                    .withDescription("Error interno al eliminar la build: " + e.getMessage())
                    .asRuntimeException());
        }
    }

    private String safeStr(String value) {
        return value != null ? value : "";
    }

    private String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}