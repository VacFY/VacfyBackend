package com.dev.vacfy.intelligence.interfaces.rest;

import com.dev.vacfy.intelligence.application.internal.commandservices.PredictService;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.ExplanationView;
import com.dev.vacfy.intelligence.domain.model.views.PredictionViews.PredictionView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/v1/intelligence/predictions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Intelligence · Predict", description = "Pronóstico térmico (código, sin IA) y explicación con IA bajo demanda")
public class PredictionsController {
    private final PredictService predictService;

    public PredictionsController(PredictService predictService) {
        this.predictService = predictService;
    }

    @GetMapping("/{contenedor}")
    @Operation(summary = "Pronóstico actual del termo",
            description = """
                    Calculado por código con las lecturas de los últimos 15 min (regresión, aceleración, oscilaciones de \
                    apertura y minutos hasta el límite si la tendencia se mantiene). Funciona sin IA.

                    - `level`: BAJO, MEDIO o ALTO (riesgo operativo, no probabilidad).
                    - `estimable=false` (`pattern=SIN_DATOS`): no hay lecturas suficientes; **el riesgo no puede estimarse**.
                    - `procedure`: procedimiento preventivo sugerido. `approved=false` = BORRADOR, aún no aprobado por salud.
                    - Con nivel ALTO sostenido se abre la alerta `RISK_FORECAST` por `/ws/alerts` (aviso preventivo).""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Pronóstico"),
            @ApiResponse(responseCode = "403", description = "El termo no está asignado a esta enfermera", content = @Content),
            @ApiResponse(responseCode = "404", description = "El termo no existe", content = @Content)
    })
    public ResponseEntity<PredictionView> current(@Parameter(example = "001") @PathVariable String contenedor, HttpServletRequest request) {
        return ResponseEntity.ok(predictService.current(RequestCaller.from(request), contenedor));
    }

    @PostMapping("/{contenedor}/explanation")
    @Operation(summary = "Explicar el pronóstico",
            description = "La IA explica en lenguaje sencillo el pronóstico ya calculado (no lo recalcula). Si la IA no está "
                    + "disponible, `generatedBy=PLANTILLA` y `aiMessage` dice por qué; el pronóstico sigue igual. "
                    + "La misma explicación se reutiliza 10 min mientras el pronóstico no cambie.")
    public ResponseEntity<ExplanationView> explain(@Parameter(example = "001") @PathVariable String contenedor, HttpServletRequest request) {
        return ResponseEntity.ok(predictService.explain(RequestCaller.from(request), contenedor));
    }
}
