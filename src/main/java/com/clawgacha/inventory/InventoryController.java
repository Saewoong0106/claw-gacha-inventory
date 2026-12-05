package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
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

import com.clawgacha.inventory.InventoryService.DraftChange;
import com.clawgacha.inventory.InventoryService.DraftSave;
import com.clawgacha.inventory.InventoryService.Machine;
import com.clawgacha.inventory.InventoryService.Rejected;
import com.clawgacha.inventory.InventoryService.SavedDraft;
import com.clawgacha.inventory.InventoryService.SavedLine;
import com.clawgacha.inventory.InventoryService.Stock;

@Controller
class InventoryController {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryController.class);
    private static final int MAX_DRAFT_ROWS = 256;
    private static final String[] DRAFT_FIELDS = allowedDraftFields();
    private static final Set<String> SORTS = Set.of("quantityAsc", "quantityDesc", "updatedDesc");
    private final InventoryService service;

    InventoryController(InventoryService service) {
        this.service = service;
    }

    @InitBinder("draft")
    void configureDraftBinding(WebDataBinder binder) {
        binder.setAutoGrowCollectionLimit(MAX_DRAFT_ROWS);
        binder.setAllowedFields(DRAFT_FIELDS);
    }

    private static String[] allowedDraftFields() {
        String[] fields = new String[3 + MAX_DRAFT_ROWS * 3];
        fields[0] = "draftMachineId";
        fields[1] = "draftRequestId";
        fields[2] = "draftPage";
        for (int i = 0; i < MAX_DRAFT_ROWS; i++) {
            String prefix = "lines[" + i + "].";
            int index = 3 + i * 3;
            fields[index] = prefix + "productId";
            fields[index + 1] = prefix + "delta";
            fields[index + 2] = prefix + "reason";
        }
        return fields;
    }

    @GetMapping("/inventory")
    String show(InventoryForms.Search search, BindingResult searchErrors,
                @RequestParam(required = false) String draftMachineId,
                @RequestParam(required = false) String draftRequestId,
                @RequestParam(defaultValue = "1") int draftPage, Model model) {
        InventoryForms.Draft draft = openDraft(draftMachineId, draftRequestId, draftPage);
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/draft")
    String saveDraft(InventoryForms.Search search, BindingResult searchErrors,
                      InventoryForms.Draft draft, BindingResult draftErrors, Model model) {
        rejectUnsupportedDraftFields(draftErrors);
        SavedDraft saved = findDraftForMachine(draft);
        if (!draftErrors.hasErrors() && validDraftTarget(draft, saved, draftErrors)) {
            List<DraftChange> changes = validateLines(draft, saved, draftErrors);
            if (!draftErrors.hasErrors() && blank(draft.getDraftRequestId()) && changes.isEmpty()) {
                draftErrors.rejectValue("lines", "empty", "신규 초안에 조정 품목을 한 개 이상 입력하세요.");
            }
            if (!draftErrors.hasErrors()) {
                if (service.isPreview()) {
                    model.addAttribute("changes", changes);
                } else {
                    try {
                        DraftSave result = service.saveDraft(draft.getDraftMachineId(), draft.getDraftRequestId(), changes);
                        draft.setDraftRequestId(result.requestId());
                        model.addAttribute("draftSave", result);
                    } catch (Rejected error) {
                        draftErrors.rejectValue("lines", "save", error.getMessage());
                    } catch (DataAccessException error) {
                        LOG.warn("Draft save failed", error);
                        draftErrors.rejectValue("lines", "save", "초안을 저장하지 못했습니다. 입력값을 확인하고 다시 시도하세요.");
                    }
                }
            }
        }
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/restock")
    String generateRestock(InventoryForms.Search search, BindingResult searchErrors,
                        InventoryForms.Restock restock, BindingResult restockErrors,
                        @RequestParam(required = false) String draftMachineId,
                        @RequestParam(required = false) String draftRequestId,
                        @RequestParam(defaultValue = "1") int draftPage, Model model) {
        if (!service.hasStore(restock.getRestockStoreId())) {
            restockErrors.rejectValue("restockStoreId", "choice", "매장을 선택하세요.");
        }
        BigInteger analysisDays = positiveDays(restockErrors, "analysisDays", restock.getAnalysisDays());
        BigInteger targetDays = positiveDays(restockErrors, "targetDays", restock.getTargetDays());
        InventoryForms.Draft draft;
        try {
            draft = openDraft(draftMachineId, draftRequestId, draftPage);
        } catch (ResponseStatusException error) {
            if (error.getStatusCode() != HttpStatus.NOT_FOUND) {
                throw error;
            }
            // An unrelated request may have been confirmed while the restock form was open.
            draft = openDraft(draftMachineId, null, draftPage);
        }
        if (!restockErrors.hasErrors()) {
            if (service.isPreview()) {
                model.addAttribute("restockChecked", true);
            } else {
                try {
                    model.addAttribute("restockResult", service.generateRestock(restock.getRestockStoreId(), analysisDays, targetDays));
                } catch (DataAccessException error) {
                    LOG.warn("Automatic restock draft generation failed", error);
                    restockErrors.reject("save", "자동 보충 초안을 생성하지 못했습니다. 다시 시도하세요.");
                }
            }
        }
        return page(search, searchErrors, draft, model);
    }

    @PostMapping("/inventory/confirm")
    String confirmDraft(InventoryForms.Search search, BindingResult searchErrors,
                             InventoryForms.Draft draft, BindingResult draftErrors, Model model) {
        rejectUnsupportedDraftFields(draftErrors);
        if (draftErrors.hasErrors()) {
            return page(search, searchErrors, draft, model);
        }
        SavedDraft saved = findDraftForMachine(draft);
        if (blank(draft.getDraftRequestId())) {
            draftErrors.rejectValue("draftRequestId", "required", "저장된 초안을 먼저 선택하세요.");
        } else if (validDraftTarget(draft, saved, draftErrors)) {
            // Confirm the stored request. Submitted edit fields are kept for redisplay after a failure.
            try {
                model.addAttribute("confirmation", service.confirm(draft.getDraftMachineId(), draft.getDraftRequestId()));
            } catch (Rejected error) {
                model.addAttribute("confirmationError", error.getMessage());
            } catch (DataAccessException error) {
                LOG.warn("Stock confirmation failed", error);
                model.addAttribute("confirmationError", "초안을 확정하지 못했습니다. 다시 시도하세요.");
            }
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
        model.addAttribute("previewMode", service.isPreview());
        BigInteger maxQuantity = validateSearch(search, errors);
        List<Stock> rows = errors.hasErrors() ? List.of() : service.search(search, maxQuantity);
        model.addAttribute("rows", rows);
        model.addAttribute("stores", service.stores());
        model.addAttribute("machines", service.machines());
        model.addAttribute("savedDrafts", service.drafts());
        model.addAttribute("filterByStore", !blank(search.getStoreId()));
        Machine machine = service.findMachine(draft.getDraftMachineId());
        SavedDraft saved = findDraftForMachine(draft);
        if (machine != null) {
            String description = "새 초안";
            if (model.containsAttribute("confirmation")) {
                description = "확정된 요청 #" + draft.getDraftRequestId();
            } else if (saved != null) {
                description = (service.isPreview() ? "저장된 예시 #" : "저장된 초안 #") + saved.getId();
            }
            model.addAttribute("draftTitle", machine.getName() + " · " + description);
        }
        model.addAttribute("savedDraft", saved);
        List<DraftRow> draftRows = new ArrayList<>();
        Map<String, Stock> items = itemsByProduct(draft.getDraftMachineId());
        int pageCount = draftPageCount(items.size());
        draft.setDraftPage(Math.max(1, Math.min(draft.getDraftPage(), pageCount)));
        model.addAttribute("draftPageCount", pageCount);
        for (InventoryForms.Line line : draft.getLines()) {
            String productId = line.getProductId();
            Stock item = items.get(productId);
            SavedLine savedLine = saved == null ? null : saved.findLine(productId);
            draftRows.add(new DraftRow(productId, item, savedLine));
        }
        model.addAttribute("draftRows", draftRows);
        return "inventory";
    }

    private BigInteger validateSearch(InventoryForms.Search search, BindingResult errors) {
        if (!blank(search.getStoreId()) && !service.hasStore(search.getStoreId())) {
            errors.rejectValue("storeId", "choice", "목록에 있는 매장을 선택하세요.");
        }
        if (!blank(search.getMachineId())) {
            Machine machine = service.findMachine(search.getMachineId());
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

    private InventoryForms.Draft openDraft(String machineId, String requestId, int page) {
        InventoryForms.Draft draft = new InventoryForms.Draft();
        SavedDraft saved = null;
        if (!blank(requestId)) {
            saved = service.findDraft(requestId);
            if (saved == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "작성 중인 초안을 찾을 수 없습니다.");
            }
            draft.setDraftRequestId(requestId);
            machineId = saved.getMachine().getId();
        }
        if (!blank(machineId)) {
            if (service.findMachine(machineId) == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "목록에 있는 기계를 선택하세요.");
            }
            draft.setDraftMachineId(machineId);
            List<Stock> items = service.itemsFor(machineId);
            int currentPage = Math.max(1, Math.min(page, draftPageCount(items.size())));
            draft.setDraftPage(currentPage);
            int start = (currentPage - 1) * MAX_DRAFT_ROWS;
            int end = start + Math.min(MAX_DRAFT_ROWS, items.size() - start);
            for (Stock item : items.subList(start, end)) {
                String productId = item.getProductId();
                SavedLine line = saved == null ? null : saved.findLine(productId);
                if (line == null) {
                    draft.getLines().add(new InventoryForms.Line(productId, "", ""));
                } else {
                    draft.getLines().add(new InventoryForms.Line(productId, String.valueOf(line.getDelta()), line.getReason()));
                }
            }
        }
        return draft;
    }

    private int draftPageCount(int itemCount) {
        return itemCount == 0 ? 1 : (itemCount - 1) / MAX_DRAFT_ROWS + 1;
    }

    private SavedDraft findDraftForMachine(InventoryForms.Draft draft) {
        SavedDraft saved = service.findDraft(draft.getDraftRequestId());
        if (saved != null && saved.getMachine().getId().equals(draft.getDraftMachineId())) {
            return saved;
        }
        return null;
    }

    private boolean validDraftTarget(InventoryForms.Draft draft, SavedDraft saved, BindingResult errors) {
        if (service.findMachine(draft.getDraftMachineId()) == null) {
            errors.rejectValue("draftMachineId", "choice", "목록에 있는 기계를 선택하세요.");
            return false;
        }
        if (!blank(draft.getDraftRequestId()) && saved == null) {
            errors.rejectValue("draftRequestId", "choice", "선택한 기계의 저장된 초안을 사용하세요.");
            return false;
        }
        return true;
    }

    private List<DraftChange> validateLines(InventoryForms.Draft draft, SavedDraft saved, BindingResult errors) {
        Set<String> seen = new HashSet<>();
        List<DraftChange> changes = new ArrayList<>();
        Map<String, Stock> items = itemsByProduct(draft.getDraftMachineId());
        for (int i = 0; i < draft.getLines().size(); i++) {
            InventoryForms.Line line = draft.getLines().get(i);
            String field = "lines[" + i + "].";
            String productId = line.getProductId();
            if (!items.containsKey(productId)) {
                errors.rejectValue(field + "productId", "placement", "선택한 기계에 배치된 상품만 입력할 수 있습니다.");
                continue;
            }
            if (!seen.add(productId)) {
                errors.rejectValue(field + "productId", "duplicate", "같은 상품을 두 번 입력할 수 없습니다.");
                continue;
            }
            SavedLine existing = saved == null ? null : saved.findLine(productId);
            if (existing == null && blank(line.getDelta()) && blank(line.getReason())) {
                continue;
            }
            BigInteger delta = integer(line.getDelta());
            String reason = line.getReason() == null ? "" : line.getReason().strip();
            boolean validDelta = delta != null && delta.signum() != 0;
            boolean validReason = !reason.isEmpty() && reason.codePointCount(0, reason.length()) <= 200;
            if (!validDelta) {
                errors.rejectValue(field + "delta", "range", "증감량은 0이 아닌 정수로 입력하세요.");
            } else if (!service.isPreview() && (delta.abs().toString().length() > 126
                    || new BigDecimal(delta).stripTrailingZeros().precision() > 38)) {
                validDelta = false;
                errors.rejectValue(field + "delta", "range", "증감량이 Oracle에서 저장할 수 있는 범위를 벗어났습니다.");
            }
            if (!validReason) {
                errors.rejectValue(field + "reason", "length", "사유를 1~200자로 입력하세요.");
            }
            if (!validDelta || !validReason) {
                continue;
            }
            if (!service.isPreview() || existing == null || !delta.equals(existing.getDelta()) || !reason.equals(existing.getReason())) {
                changes.add(new DraftChange(productId, delta, reason));
            }
        }
        return changes;
    }

    private Map<String, Stock> itemsByProduct(String machineId) {
        Map<String, Stock> items = new LinkedHashMap<>();
        if (!blank(machineId)) {
            for (Stock item : service.itemsFor(machineId)) {
                items.put(item.getProductId(), item);
            }
        }
        return items;
    }

    private BigInteger positiveDays(BindingResult errors, String field, String value) {
        BigInteger days = integer(value);
        if (days == null || days.signum() <= 0) {
            errors.rejectValue(field, "range", "일수는 양의 정수로 입력하세요.");
        } else if (!service.isPreview() && new BigDecimal(days).precision() > 38) {
            errors.rejectValue(field, "range", "일수는 Oracle에서 정확히 처리할 수 있는 38자리 이하로 입력하세요.");
        }
        return days;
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

    static class DraftRow {
        private final String productName;
        private final String quantity;
        private final String savedDelta;
        private final String savedReason;

        DraftRow(String productId, Stock item, SavedLine saved) {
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
