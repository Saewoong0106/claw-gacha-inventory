package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.clawgacha.inventory.AnalyticsForms.DiagnosisFilter;
import com.clawgacha.inventory.AnalyticsForms.InspectForm;
import com.clawgacha.inventory.AnalyticsForms.ModuleFilter;
import com.clawgacha.inventory.AnalyticsForms.OverviewFilter;
import com.clawgacha.inventory.AnalyticsService.DiagnosisQuery;
import com.clawgacha.inventory.AnalyticsService.ModuleQuery;
import com.clawgacha.inventory.AnalyticsService.OverviewQuery;
import com.clawgacha.inventory.AnalyticsService.Rejected;

@Controller
class AnalyticsController {
    private static final Logger LOG = LoggerFactory.getLogger(AnalyticsController.class);
    private static final List<String> MACHINE_TYPES = List.of("인형뽑기", "가챠");

    private final AnalyticsService service;

    AnalyticsController(AnalyticsService service) {
        this.service = service;
    }

    @InitBinder("inspect")
    void bindInspection(WebDataBinder binder) {
        binder.setAllowedFields("machineIds");
    }

    @GetMapping("/overview")
    String overview(@ModelAttribute("overviewFilter") OverviewFilter form, BindingResult errors, Model model) {
        store(form.getStoreId(), "storeId", errors);
        choice(form.getMachineType(), "machineType", MACHINE_TYPES, false, errors);
        Period period = period(form.getStartDate(), form.getEndDate(), "startDate", "endDate", false, errors);
        if (!errors.hasErrors()) {
            model.addAttribute("report", service.overview(new OverviewQuery(
                form.getStoreId(), form.getMachineType(), period.start(), period.end())));
        }
        options(model);
        return "overview";
    }

    @GetMapping("/analytics")
    String analytics(@ModelAttribute("moduleFilter") ModuleFilter moduleForm, BindingResult moduleErrors,
                     @ModelAttribute("diagnosisFilter") DiagnosisFilter diagnosisForm, BindingResult diagnosisErrors,
                     @RequestParam(required = false) String run, Model model) {
        AnalyticsModule module = AnalyticsModule.fromCode(moduleForm.getModule());
        if (module == null) {
            moduleErrors.rejectValue("module", "choice", "목록에 있는 분석을 선택하세요.");
        } else if ("module".equals(run)) {
            ModuleQuery query = moduleQuery(module, moduleForm, moduleErrors);
            if (!moduleErrors.hasErrors()) {
                model.addAttribute("moduleReport", service.runModule(query));
            }
        }
        if ("diagnosis".equals(run)) {
            DiagnosisQuery query = diagnosis(diagnosisForm, diagnosisErrors);
            if (!diagnosisErrors.hasErrors()) {
                model.addAttribute("diagnosisReport", service.diagnose(query));
            }
        }
        return analyticsPage(module, model);
    }

    @PostMapping("/analytics/inspect")
    String inspect(@ModelAttribute("diagnosisFilter") DiagnosisFilter form, BindingResult diagnosisErrors,
                   @ModelAttribute("inspect") InspectForm inspect, BindingResult inspectErrors,
                   Model model, RedirectAttributes redirect) {
        DiagnosisQuery query = diagnosis(form, diagnosisErrors);
        if (inspect.getMachineIds().isEmpty()) {
            inspectErrors.rejectValue("machineIds", "required", "점검으로 전환할 기계를 선택하세요.");
        }
        if (!diagnosisErrors.hasErrors() && !inspectErrors.hasErrors()) {
            try {
                var outcome = service.transitionToInspection(query, inspect.getMachineIds());
                redirect.addFlashAttribute("inspectionOutcome", outcome);
                redirect.addAttribute("run", "diagnosis");
                redirect.addAttribute("diagStoreId", form.getDiagStoreId());
                redirect.addAttribute("diagStartDate", form.getDiagStartDate());
                redirect.addAttribute("diagEndDate", form.getDiagEndDate());
                redirect.addAttribute("diagMinPlays", form.getDiagMinPlays());
                redirect.addAttribute("diagAllowedDeviation", form.getDiagAllowedDeviation());
                redirect.addAttribute("diagSort", form.getDiagSort());
                return "redirect:/analytics#diagnosis";
            } catch (Rejected error) {
                inspectErrors.rejectValue("machineIds", "rejected", error.getMessage());
            } catch (DataAccessException error) {
                LOG.warn("Inspection update failed", error);
                inspectErrors.rejectValue("machineIds", "writeFailed", "점검 상태를 저장하지 못했습니다. 다시 시도하세요.");
            }
        }
        if (!diagnosisErrors.hasErrors()) {
            model.addAttribute("diagnosisReport", service.diagnose(query));
        }
        model.addAttribute("moduleFilter", new ModuleFilter());
        return analyticsPage(AnalyticsModule.M1, model);
    }

    private String analyticsPage(AnalyticsModule module, Model model) {
        options(model);
        model.addAttribute("modules", AnalyticsModule.values());
        model.addAttribute("selectedModule", module == null ? AnalyticsModule.M1 : module);
        model.addAttribute("diagnosisSorts", AnalyticsModule.M9.getSorts());
        model.addAttribute("regions", service.regions());
        model.addAttribute("productTypes", service.productTypes());
        if (!model.containsAttribute("inspect")) {
            model.addAttribute("inspect", new InspectForm());
        }
        return "analytics";
    }

    private void options(Model model) {
        model.addAttribute("stores", service.stores());
        model.addAttribute("machineTypes", MACHINE_TYPES);
        model.addAttribute("previewMode", service.isPreview());
    }

    private ModuleQuery moduleQuery(AnalyticsModule module, ModuleFilter form, BindingResult errors) {
        Period period = module.isUsesPeriod()
            ? period(form.getStartDate(), form.getEndDate(), "startDate", "endDate", true, errors)
            : new Period(null, null);
        List<String> regions = module.isUsesBaseRegion() || module.isUsesRegion() ? service.regions() : List.of();
        if (module.isUsesRegion()) {
            choice(form.getRegion(), "region", regions, false, errors);
        }
        if (module.isUsesBaseRegion()) {
            choice(form.getBaseRegion(), "baseRegion", regions, true, errors);
        }
        if (module.isUsesStore()) {
            store(form.getStoreId(), "storeId", errors);
        }
        if (module.isUsesMachineType()) {
            choice(form.getMachineType(), "machineType", MACHINE_TYPES, false, errors);
        }
        if (module.isUsesProductType()) {
            choice(form.getProductType(), "productType", service.productTypes(), false, errors);
        }
        String sort = blank(form.getSort()) ? module.getDefaultSort() : form.getSort();
        if (!module.getSorts().containsKey(sort)) {
            errors.rejectValue("sort", "choice", "이 분석에서 지원하는 정렬을 선택하세요.");
        }
        int topN = module.isUsesTopN() ? positiveInt(form.getTopN(), "topN", errors) : 0;
        int minimum = module.isUsesMinPlaysAndDeviation() ? positiveInt(form.getMinPlays(), "minPlays", errors) : 0;
        BigDecimal deviation = module.isUsesMinPlaysAndDeviation()
            ? deviation(form.getAllowedDeviation(), "allowedDeviation", errors) : BigDecimal.ZERO;
        return new ModuleQuery(module, period.start(), period.end(), module.isUsesRegion() ? form.getRegion() : null,
            module.isUsesBaseRegion() ? form.getBaseRegion() : null, module.isUsesStore() ? form.getStoreId() : null,
            module.isUsesMachineType() ? form.getMachineType() : null, module.isUsesProductType() ? form.getProductType() : null,
            topN, minimum, deviation, sort);
    }

    private DiagnosisQuery diagnosis(DiagnosisFilter form, BindingResult errors) {
        store(form.getDiagStoreId(), "diagStoreId", errors);
        Period period = period(form.getDiagStartDate(), form.getDiagEndDate(), "diagStartDate", "diagEndDate", true, errors);
        int minimum = positiveInt(form.getDiagMinPlays(), "diagMinPlays", errors);
        BigDecimal deviation = deviation(form.getDiagAllowedDeviation(), "diagAllowedDeviation", errors);
        if (blank(form.getDiagSort()) || !AnalyticsModule.M9.getSorts().containsKey(form.getDiagSort())) {
            errors.rejectValue("diagSort", "choice", "진단 정렬을 선택하세요.");
        }
        return new DiagnosisQuery(form.getDiagStoreId(), period.start(), period.end(), minimum, deviation, form.getDiagSort());
    }

    private void store(String value, String field, BindingResult errors) {
        if (!blank(value) && !service.hasStore(value)) {
            errors.rejectValue(field, "choice", "목록에 있는 매장을 선택하세요.");
        }
    }

    private void choice(String value, String field, List<String> options, boolean required, BindingResult errors) {
        if (blank(value) ? required : !options.contains(value)) {
            errors.rejectValue(field, "choice", "목록에 있는 값을 선택하세요.");
        }
    }

    private Period period(String from, String through, String fromField, String throughField, boolean required,
                          BindingResult errors) {
        LocalDate start = date(from, fromField, required, errors);
        LocalDate end = date(through, throughField, required, errors);
        if (start != null && end != null && end.isBefore(start)) {
            errors.rejectValue(throughField, "dateOrder", "종료일은 시작일과 같거나 이후여야 합니다.");
        }
        return new Period(start, end);
    }

    private LocalDate date(String value, String field, boolean required, BindingResult errors) {
        if (blank(value)) {
            if (required) {
                errors.rejectValue(field, "required", "날짜를 입력하세요.");
            }
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value);
            if (date.getYear() >= 1 && date.getYear() <= 9999) {
                return date;
            }
        } catch (DateTimeParseException ignored) {
            // Keep the submitted text for redisplay.
        }
        errors.rejectValue(field, "date", "올바른 날짜를 입력하세요.");
        return null;
    }

    private int positiveInt(String value, String field, BindingResult errors) {
        if (value != null && value.strip().matches("[0-9]+")) {
            try {
                int parsed = Integer.parseInt(value.strip());
                if (parsed > 0) {
                    return parsed;
                }
            } catch (NumberFormatException ignored) {
                // The result count has to fit the JDBC integer parameter.
            }
        }
        errors.rejectValue(field, "range", "1 이상의 정수를 입력하세요.");
        return 0;
    }

    private BigDecimal deviation(String value, String field, BindingResult errors) {
        if (value != null && value.strip().matches("[0-9]+(\\.[0-9]+)?")) {
            BigDecimal parsed = new BigDecimal(value.strip()).stripTrailingZeros();
            int exponent = parsed.precision() - parsed.scale() - 1;
            if (parsed.precision() <= 38 && exponent >= -130 && parsed.compareTo(BigDecimal.valueOf(100)) <= 0) {
                return parsed;
            }
        }
        errors.rejectValue(field, "range", "허용편차를 0~100%p 사이로 입력하세요.");
        return BigDecimal.ZERO;
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private record Period(LocalDate start, LocalDate end) {
    }
}
