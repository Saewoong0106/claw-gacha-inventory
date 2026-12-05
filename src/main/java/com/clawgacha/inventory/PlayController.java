package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.clawgacha.inventory.PlayService.CorrectPlayCommand;
import com.clawgacha.inventory.PlayService.CreatePlayCommand;
import com.clawgacha.inventory.PlayService.MachineOption;
import com.clawgacha.inventory.PlayService.PlacementOption;
import com.clawgacha.inventory.PlayService.PlayRecord;
import com.clawgacha.inventory.PlayService.PlaySearchCriteria;
import com.clawgacha.inventory.PlayService.Rejected;
import com.clawgacha.inventory.PlayService.VersionConflict;

@Controller
@RequestMapping("/plays")
class PlayController {
    private static final List<String> RESULTS = List.of("성공", "실패");
    private static final Logger LOG = LoggerFactory.getLogger(PlayController.class);
    private final PlayService service;

    PlayController(PlayService service) {
        this.service = service;
    }

    @GetMapping
    String show(@ModelAttribute("filter") PlayForms.Filter filter, BindingResult filterErrors,
                @RequestParam(required = false) String edit, Model model) {
        PlayRecord selected = blank(edit) ? null : service.findPlay(edit);
        if (!blank(edit) && selected == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "플레이 기록을 찾을 수 없습니다.");
        }
        return render(filter, filterErrors, selected, model);
    }

    @PostMapping("/register")
    String register(@ModelAttribute("filter") PlayForms.Filter filter, BindingResult filterErrors,
                    @ModelAttribute("createPlay") PlayForms.Create form, BindingResult errors,
                    @RequestParam(required = false) String edit, Model model, RedirectAttributes redirect) {
        validateRegistration(form, errors);
        BigDecimal amount = amount(form.getPaidAmount(), errors);
        LocalDateTime playedAt = playedAt(form.getPlayedAt(), errors);
        if (!errors.hasErrors()) {
            try {
                var result = service.createPlay(new CreatePlayCommand(form.getCreateStoreId(), form.getCreateMachineId(),
                    form.getCreateProductId(), form.getCreateResult(), amount, playedAt));
                redirect.addFlashAttribute("createdPlay", result);
                if (!service.isPreview()) {
                    redirect.addAttribute("edit", result.playId());
                }
                keepFilter(filter, redirect);
                return "redirect:/plays#play-registration";
            } catch (Rejected error) {
                errors.reject("registrationRejected", error.getMessage());
            } catch (DataAccessException error) {
                LOG.warn("Play registration failed", error);
                errors.reject("registrationFailed", "플레이를 저장하지 못했습니다. 다시 시도하세요.");
            }
        }
        return render(filter, filterErrors, blank(edit) ? null : service.findPlay(edit), model);
    }

    @PostMapping("/correct")
    String correct(@ModelAttribute("filter") PlayForms.Filter filter, BindingResult filterErrors,
                   @ModelAttribute("correction") PlayForms.Correction form, BindingResult errors,
                   Model model, RedirectAttributes redirect) {
        String reason = form.getReason() == null ? "" : form.getReason().strip();
        PlayRecord selected = blank(form.getPlayId()) ? null : service.findPlay(form.getPlayId());
        if (selected == null || !selected.id().equals(form.getPlayId())) {
            errors.rejectValue("playId", "choice", "정정할 플레이 기록을 선택하세요.");
        }
        if (!validResult(form.getNewResult())) {
            errors.rejectValue("newResult", "choice", "성공 또는 실패를 선택하세요.");
        }
        if (selected != null && !isPlaced(service.placementsFor(selected.machineId()), form.getNewProductId())) {
            errors.rejectValue("newProductId", "choice", "이 기계에 배치된 상품을 선택하세요.");
        }
        if (reason.isEmpty() || reason.codePointCount(0, reason.length()) > 200) {
            errors.rejectValue("reason", "length", "정정 사유를 1~200자로 입력하세요.");
        }
        int version = expectedVersion(form.getExpectedVersion(), errors);
        if (!errors.hasErrors()) {
            try {
                var result = service.correctPlay(new CorrectPlayCommand(
                    selected.id(), version, form.getNewResult(), form.getNewProductId(), reason));
                redirect.addFlashAttribute("correctionOutcome", result);
                redirect.addAttribute("edit", selected.id());
                keepFilter(filter, redirect);
                return "redirect:/plays#play-correction";
            } catch (VersionConflict error) {
                errors.reject("versionConflict", error.getMessage());
                model.addAttribute("versionConflict", true);
                selected = service.findPlay(selected.id());
            } catch (Rejected error) {
                errors.reject("correctionRejected", error.getMessage());
            } catch (DataAccessException error) {
                LOG.warn("Play correction failed", error);
                errors.reject("correctionFailed", "정정을 저장하지 못했습니다. 다시 시도하세요.");
            }
        }
        return render(filter, filterErrors, selected, model);
    }

    private void validateRegistration(PlayForms.Create form, BindingResult errors) {
        if (!service.hasStore(form.getCreateStoreId())) {
            errors.rejectValue("createStoreId", "choice", "목록에 있는 매장을 선택하세요.");
        }
        MachineOption machine = service.findMachine(form.getCreateMachineId());
        if (machine == null || !machine.id().equals(form.getCreateMachineId())
                || !machine.storeId().equals(form.getCreateStoreId()) || !"운영".equals(machine.status())) {
            errors.rejectValue("createMachineId", "choice", "선택한 매장의 운영 기계를 선택하세요.");
        }
        if (machine != null && !isPlaced(service.placementsFor(machine.id()), form.getCreateProductId())) {
            errors.rejectValue("createProductId", "choice", "이 기계에 배치된 상품을 선택하세요.");
        }
        if (!validResult(form.getCreateResult())) {
            errors.rejectValue("createResult", "choice", "성공 또는 실패를 선택하세요.");
        }
    }

    private String render(PlayForms.Filter filter, BindingResult filterErrors, PlayRecord selected, Model model) {
        PlaySearchCriteria criteria = searchCriteria(filter, filterErrors);
        model.addAttribute("plays", filterErrors.hasErrors() ? List.of() : service.searchPlays(criteria));
        model.addAttribute("stores", service.stores());
        List<MachineOption> machines = service.machines();
        model.addAttribute("machines", machines);
        model.addAttribute("operatingMachines", machines.stream().filter(machine -> "운영".equals(machine.status())).toList());
        model.addAttribute("placements", service.placements());
        model.addAttribute("resultOptions", RESULTS);
        model.addAttribute("previewMode", service.isPreview());
        if (!model.containsAttribute("createPlay")) {
            var form = new PlayForms.Create();
            form.setPlayedAt(LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).toString());
            model.addAttribute("createPlay", form);
        }
        if (selected != null) {
            model.addAttribute("selectedPlay", selected);
            model.addAttribute("correctionProducts", service.placementsFor(selected.machineId()));
            model.addAttribute("correctionLogs", service.correctionsFor(selected.id()));
            if (!model.containsAttribute("correction")) {
                var form = new PlayForms.Correction();
                form.setPlayId(selected.id());
                form.setExpectedVersion(Integer.toString(selected.version()));
                form.setNewResult(selected.resultStatus());
                form.setNewProductId(selected.productId());
                model.addAttribute("correction", form);
            }
        }
        return "plays";
    }

    private PlaySearchCriteria searchCriteria(PlayForms.Filter filter, BindingResult errors) {
        if (!blank(filter.getStoreId()) && !service.hasStore(filter.getStoreId())) {
            errors.rejectValue("storeId", "choice", "목록에 있는 매장을 선택하세요.");
        }
        if (!blank(filter.getMachineId())) {
            MachineOption machine = service.findMachine(filter.getMachineId());
            if (machine == null || !machine.id().equals(filter.getMachineId())
                    || (!blank(filter.getStoreId()) && !machine.storeId().equals(filter.getStoreId()))) {
                errors.rejectValue("machineId", "choice", "선택한 매장의 기계를 선택하세요.");
            }
        }
        if (!blank(filter.getResultStatus()) && !validResult(filter.getResultStatus())) {
            errors.rejectValue("resultStatus", "choice", "성공 또는 실패를 선택하세요.");
        }
        LocalDate start = date(filter.getStartDate(), "startDate", errors);
        LocalDate end = date(filter.getEndDate(), "endDate", errors);
        if (start != null && end != null && end.isBefore(start)) {
            errors.rejectValue("endDate", "range", "종료일은 시작일과 같거나 이후여야 합니다.");
        }
        return new PlaySearchCriteria(filter.getStoreId(), filter.getMachineId(), filter.getResultStatus(), start, end);
    }

    private LocalDate date(String value, String field, BindingResult errors) {
        if (blank(value)) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() >= 1 && date.getYear() <= 9999) {
                return date;
            }
        } catch (DateTimeParseException ignored) {
            // The submitted text is retained for the form.
        }
        errors.rejectValue(field, "date", "올바른 날짜를 입력하세요.");
        return null;
    }

    private LocalDateTime playedAt(String value, BindingResult errors) {
        if (!blank(value)) {
            try {
                LocalDateTime dateTime = LocalDateTime.parse(value);
                if (dateTime.getYear() >= 1 && dateTime.getYear() <= 9999 && dateTime.getNano() == 0) {
                    return dateTime;
                }
            } catch (DateTimeParseException ignored) {
                // The submitted text is retained for the form.
            }
        }
        errors.rejectValue("playedAt", "dateTime", "올바른 플레이 일시를 입력하세요.");
        return null;
    }

    private BigDecimal amount(String value, BindingResult errors) {
        if (value != null && value.strip().matches("[0-9]+(\\.[0-9]+)?")) {
            var amount = new BigDecimal(value.strip()).stripTrailingZeros();
            int exponent = amount.precision() - amount.scale() - 1;
            if (amount.precision() <= 38 && exponent >= -130 && exponent <= 125) {
                return amount;
            }
        }
        errors.rejectValue("paidAmount", "range", "결제 금액은 Oracle에서 저장할 수 있는 0 이상의 수로 입력하세요.");
        return null;
    }

    private int expectedVersion(String value, BindingResult errors) {
        try {
            int version = Integer.parseInt(value);
            if (version > 0) {
                return version;
            }
        } catch (NumberFormatException ignored) {
            // Invalid hidden field values require reopening the record.
        }
        errors.rejectValue("expectedVersion", "range", "플레이 기록을 다시 열어 조회 버전을 확인하세요.");
        return 0;
    }

    private void keepFilter(PlayForms.Filter filter, RedirectAttributes redirect) {
        redirect.addAttribute("storeId", Objects.toString(filter.getStoreId(), ""));
        redirect.addAttribute("machineId", Objects.toString(filter.getMachineId(), ""));
        redirect.addAttribute("resultStatus", Objects.toString(filter.getResultStatus(), ""));
        redirect.addAttribute("startDate", Objects.toString(filter.getStartDate(), ""));
        redirect.addAttribute("endDate", Objects.toString(filter.getEndDate(), ""));
    }

    private boolean isPlaced(List<PlacementOption> placements, String productId) {
        return placements.stream().anyMatch(item -> item.productId().equals(productId));
    }

    private boolean validResult(String value) {
        return value != null && RESULTS.contains(value);
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
