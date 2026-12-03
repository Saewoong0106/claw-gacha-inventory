package com.clawgacha.inventory;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
class InventoryController {
    private static final int MAX_DRAFT_ROWS = 256;
    private static final String[] DRAFT_FIELDS = allowedDraftFields();
    private static final Set<String> SORTS = Set.of("quantityAsc", "quantityDesc", "updatedDesc");
    private final InventoryPreview preview;

    InventoryController(InventoryPreview preview) {
        this.preview = preview;
    }

    @InitBinder("draft")
    void configureDraftBinding(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(MAX_DRAFT_ROWS);
        binder.setAllowedFields(DRAFT_FIELDS);
    }

    private static String[] allowedDraftFields() {
        String[] fields = new String[2 + MAX_DRAFT_ROWS * 3];
        fields[0] = "draftMachineId";
        fields[1] = "draftRequestId";
        for (int i = 0; i < MAX_DRAFT_ROWS; i++) {
            String prefix = "lines[" + i + "].";
            int index = 2 + i * 3;
            fields[index] = prefix + "productId";
            fields[index + 1] = prefix + "delta";
            fields[index + 2] = prefix + "reason";
        }
        return fields;
    }

    @GetMapping("/inventory")
    String show(InventoryForms.Search search, BindingResult searchErrors,
                @RequestParam(required = false) String draftMachineId,
                @RequestParam(required = false) String draftRequestId, Model model) {
        InventoryForms.Draft draft = openDraft(draftMachineId, draftRequestId);
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/draft")
    String checkDraft(InventoryForms.Search search, BindingResult searchErrors,
                      InventoryForms.Draft draft, BindingResult draftErrors, Model model) {
        rejectUnsupportedDraftFields(draftErrors);
        InventoryPreview.SavedDraft saved = findDraftForMachine(draft);
        if (!draftErrors.hasErrors() && validDraftTarget(draft, saved, draftErrors)) {
            List<DraftChange> changes = validateLines(draft, saved, draftErrors);
            if (!draftErrors.hasErrors() && blank(draft.getDraftRequestId()) && changes.isEmpty()) {
                draftErrors.rejectValue("lines", "empty", "신규 초안에 조정 품목을 한 개 이상 입력하세요.");
            }
            if (!draftErrors.hasErrors()) {
                model.addAttribute("changes", changes);
            }
        }
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/restock")
    String checkRestock(InventoryForms.Search search, BindingResult searchErrors,
                        InventoryForms.Restock restock, BindingResult restockErrors,
                        @RequestParam(required = false) String draftMachineId,
                        @RequestParam(required = false) String draftRequestId, Model model) {
        if (!preview.hasStore(restock.getRestockStoreId())) {
            restockErrors.rejectValue("restockStoreId", "choice", "매장을 선택하세요.");
        }
        requirePositiveDays(restockErrors, "analysisDays", restock.getAnalysisDays());
        requirePositiveDays(restockErrors, "targetDays", restock.getTargetDays());
        if (!restockErrors.hasErrors()) {
            model.addAttribute("restockChecked", true);
        }
        InventoryForms.Draft draft = openDraft(draftMachineId, draftRequestId);
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/confirm")
    String checkConfirmation(InventoryForms.Search search, BindingResult searchErrors,
                             InventoryForms.Draft draft, BindingResult draftErrors, Model model) {
        rejectUnsupportedDraftFields(draftErrors);
        if (draftErrors.hasErrors()) {
            return page(search, searchErrors, draft, model);
        }
        InventoryPreview.SavedDraft saved = findDraftForMachine(draft);
        if (blank(draft.getDraftRequestId())) {
            draftErrors.rejectValue("draftRequestId", "required", "저장된 초안을 먼저 선택하세요.");
        } else if (validDraftTarget(draft, saved, draftErrors)) {
            // 미저장 편집값은 화면 복원에만 사용한다. 확정 대상은 저장된 요청이다.
            model.addAttribute("confirmationError", saved.getShortageExample());
        }
        return page(search, searchErrors, draft, model);
    }

    private void rejectUnsupportedDraftFields(BindingResult errors) {
        for (String field : errors.getSuppressedFields()) {
            if (field.equals("lines") || field.startsWith("lines[")) {
                errors.rejectValue("lines", "invalidRows",
                    "조정 품목의 입력 형식을 확인하세요. 한 번에 최대 " + MAX_DRAFT_ROWS + "행까지 입력할 수 있습니다.");
                return;
            }
        }
    }

    private String page(InventoryForms.Search search, BindingResult errors, InventoryForms.Draft draft, Model model) {
        if (!model.containsAttribute("draft")) {
            model.addAttribute("draft", draft);
        }
        if (!model.containsAttribute("restock")) {
            model.addAttribute("restock", new InventoryForms.Restock());
        }
        BigInteger maxQuantity = validateSearch(search, errors);
        List<InventoryPreview.Stock> rows = errors.hasErrors() ? List.of() : preview.search(search, maxQuantity);
        model.addAttribute("rows", rows);
        model.addAttribute("stores", preview.stores());
        model.addAttribute("machines", preview.machines());
        model.addAttribute("savedDrafts", preview.drafts());
        model.addAttribute("filterByStore", !blank(search.getStoreId()));
        InventoryPreview.Machine machine = preview.findMachine(draft.getDraftMachineId());
        InventoryPreview.SavedDraft saved = findDraftForMachine(draft);
        if (machine != null) {
            String description = saved == null ? "새 초안" : "저장된 예시 #" + saved.getId();
            model.addAttribute("draftTitle", machine.getName() + " · " + description);
        }
        model.addAttribute("savedDraft", saved);
        List<DraftRow> draftRows = new ArrayList<>();
        for (InventoryForms.Line line : draft.getLines()) {
            String productId = line.getProductId();
            InventoryPreview.Stock item = preview.findStock(draft.getDraftMachineId(), productId);
            InventoryPreview.SavedLine savedLine = saved == null ? null : saved.findLine(productId);
            draftRows.add(new DraftRow(productId, item, savedLine));
        }
        model.addAttribute("draftRows", draftRows);
        return "inventory";
    }

    private BigInteger validateSearch(InventoryForms.Search search, BindingResult errors) {
        if (!blank(search.getStoreId()) && !preview.hasStore(search.getStoreId())) {
            errors.rejectValue("storeId", "choice", "목록에 있는 매장을 선택하세요.");
        }
        if (!blank(search.getMachineId())) {
            InventoryPreview.Machine machine = preview.findMachine(search.getMachineId());
            if (machine == null || (!blank(search.getStoreId()) && !machine.getStore().getId().equals(search.getStoreId()))) {
                errors.rejectValue("machineId", "choice", "선택한 매장에 속한 기계를 선택하세요.");
            }
        }
        if (search.getSort() == null || !SORTS.contains(search.getSort())) {
            errors.rejectValue("sort", "choice", "목록에 있는 정렬 기준을 선택하세요.");
        }
        if (blank(search.getMaxQuantity())) {
            return null;
        }
        BigInteger max = integer(search.getMaxQuantity());
        if (max == null || max.signum() < 0) {
            errors.rejectValue("maxQuantity", "range", "최대 수량은 0 이상의 정수로 입력하세요.");
        }
        return max;
    }

    private InventoryForms.Draft openDraft(String machineId, String requestId) {
        InventoryForms.Draft draft = new InventoryForms.Draft();
        InventoryPreview.SavedDraft saved = null;
        if (!blank(requestId)) {
            saved = preview.findDraft(requestId);
            if (saved == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "예시 초안을 찾을 수 없습니다.");
            }
            draft.setDraftRequestId(requestId);
            machineId = saved.getMachine().getId();
        }
        if (!blank(machineId)) {
            if (preview.findMachine(machineId) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "목록에 있는 기계를 선택하세요.");
            }
            draft.setDraftMachineId(machineId);
            for (InventoryPreview.Stock item : preview.itemsFor(machineId)) {
                String productId = item.getProductId();
                InventoryPreview.SavedLine line = saved == null ? null : saved.findLine(productId);
                if (line == null) {
                    draft.getLines().add(new InventoryForms.Line(productId, "", ""));
                } else {
                    draft.getLines().add(new InventoryForms.Line(productId, String.valueOf(line.getDelta()), line.getReason()));
                }
            }
        }
        return draft;
    }

    private InventoryPreview.SavedDraft findDraftForMachine(InventoryForms.Draft draft) {
        InventoryPreview.SavedDraft saved = preview.findDraft(draft.getDraftRequestId());
        if (saved != null && saved.getMachine().getId().equals(draft.getDraftMachineId())) {
            return saved;
        }
        return null;
    }

    private boolean validDraftTarget(InventoryForms.Draft draft, InventoryPreview.SavedDraft saved, BindingResult errors) {
        if (preview.findMachine(draft.getDraftMachineId()) == null) {
            errors.rejectValue("draftMachineId", "choice", "목록에 있는 기계를 선택하세요.");
            return false;
        }
        if (!blank(draft.getDraftRequestId()) && saved == null) {
            errors.rejectValue("draftRequestId", "choice", "선택한 기계의 저장된 초안을 사용하세요.");
            return false;
        }
        return true;
    }

    private List<DraftChange> validateLines(InventoryForms.Draft draft, InventoryPreview.SavedDraft saved, BindingResult errors) {
        Set<String> seen = new HashSet<>();
        List<DraftChange> changes = new ArrayList<>();
        for (int i = 0; i < draft.getLines().size(); i++) {
            InventoryForms.Line line = draft.getLines().get(i);
            String field = "lines[" + i + "].";
            String productId = line.getProductId();
            if (preview.findStock(draft.getDraftMachineId(), productId) == null) {
                errors.rejectValue(field + "productId", "placement", "선택한 기계에 배치된 상품만 입력할 수 있습니다.");
                continue;
            }
            if (!seen.add(productId)) {
                errors.rejectValue(field + "productId", "duplicate", "같은 상품을 두 번 입력할 수 없습니다.");
                continue;
            }
            InventoryPreview.SavedLine existing = saved == null ? null : saved.findLine(productId);
            if (existing == null && blank(line.getDelta()) && blank(line.getReason())) {
                continue;
            }
            BigInteger delta = integer(line.getDelta());
            String reason = line.getReason() == null ? "" : line.getReason().strip();
            boolean validDelta = delta != null && delta.signum() != 0;
            boolean validReason = !reason.isEmpty() && reason.length() <= 200;
            if (!validDelta) {
                errors.rejectValue(field + "delta", "range", "증감량은 0이 아닌 정수로 입력하세요.");
            }
            if (!validReason) {
                errors.rejectValue(field + "reason", "length", "사유를 1~200자로 입력하세요.");
            }
            if (!validDelta || !validReason) {
                continue;
            }
            if (existing == null || !delta.equals(BigInteger.valueOf(existing.getDelta())) || !reason.equals(existing.getReason())) {
                changes.add(new DraftChange(productId, delta, reason));
            }
        }
        return changes;
    }

    private void requirePositiveDays(BindingResult errors, String field, String value) {
        BigInteger days = integer(value);
        if (days == null || days.signum() <= 0) {
            errors.rejectValue(field, "range", "일수는 양의 정수로 입력하세요.");
        }
    }

    private BigInteger integer(String value) {
        if (value == null || !value.strip().matches("[+-]?[0-9]+")) {
            return null;
        }
        return new BigInteger(value.strip());
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    static class DraftChange {
        private final String productId;
        private final BigInteger delta;
        private final String reason;

        DraftChange(String productId, BigInteger delta, String reason) {
            this.productId = productId;
            this.delta = delta;
            this.reason = reason;
        }

        public String getProductId() {
            return productId;
        }

        public BigInteger getDelta() {
            return delta;
        }

        public String getReason() {
            return reason;
        }
    }

    static class DraftRow {
        private final String productName;
        private final String quantity;
        private final String savedDelta;
        private final String savedReason;

        DraftRow(String productId, InventoryPreview.Stock item, InventoryPreview.SavedLine saved) {
            if (item == null) {
                productName = productId == null || productId.isBlank() ? "상품 ID 없음" : productId;
                quantity = "—";
            } else {
                productName = item.getProductName();
                quantity = String.valueOf(item.getQuantity());
            }
            if (saved == null) {
                savedDelta = "—";
                savedReason = "—";
            } else {
                savedDelta = String.valueOf(saved.getDelta());
                savedReason = saved.getReason();
            }
        }

        public String getProductName() {
            return productName;
        }

        public String getQuantity() {
            return quantity;
        }

        public String getSavedDelta() {
            return savedDelta;
        }

        public String getSavedReason() {
            return savedReason;
        }
    }
}
