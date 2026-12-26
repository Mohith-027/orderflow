package io.github.mohith027.orderflow.assistant;

import java.math.BigDecimal;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;

@RestController
@Profile("postgres")
class OperationsAssistantController {
    private final OperationsReport report;
    private final AssistantModel model;
    private final ObjectMapper json;

    OperationsAssistantController(OperationsReport report, AssistantModel model, ObjectMapper json) {
        this.report = report;
        this.model = model;
        this.json = json;
    }

    record Summary(String focus, String salesSummary, String inventorySummary, OperationsReport.Snapshot evidence) {}

    @PostMapping("/api/v1/admin/assistant/operations")
    Summary summarise(@RequestParam(defaultValue = "7") @Min(1) @Max(90) int days) {
        var snapshot = report.read(days);
        var sales = snapshot.sales();
        var inventory = snapshot.stock();
        String answer = model.ask("""
                Review the aggregate simulated sales and current stock data supplied here.
                Select the most useful area to review first. Output only INVENTORY or SALES.
                Choose INVENTORY for low or unavailable stock that warrants attention.
                """, json.writeValueAsString(snapshot));
        String focus = answer != null && answer.strip().equals("INVENTORY") ? "INVENTORY" : "SALES";

        String salesSummary = "%d orders and %d captured payments, with INR %s net after INR %s in refunds."
                .formatted(sales.ordersPlaced(), sales.capturedPayments(),
                        rupees(sales.grossPaise().subtract(sales.refundedPaise())), rupees(sales.refundedPaise()));
        String inventorySummary = "%d of %d tracked SKUs are out of stock. %d have one to five units available."
                .formatted(inventory.outOfStockSkus(), inventory.trackedSkus(), inventory.lowStockSkus());
        return new Summary(focus, salesSummary, inventorySummary, snapshot);
    }

    private static String rupees(BigDecimal paise) {
        return paise.movePointLeft(2).setScale(2).toPlainString();
    }
}
