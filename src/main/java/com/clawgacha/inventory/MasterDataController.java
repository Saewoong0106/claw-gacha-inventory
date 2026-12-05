package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@Controller
class MasterDataController {
    private static final String CLAW_MACHINE = "인형뽑기";
    private static final String GACHA_MACHINE = "가챠";
    private static final List<String> MACHINE_TYPES = List.of(CLAW_MACHINE, GACHA_MACHINE);
    private static final List<String> MACHINE_STATUSES = List.of("운영", "점검", "고장");

    private final MasterDataService service;

    MasterDataController(MasterDataService service) {
        this.service = service;
    }

    @GetMapping("/master-data")
    String show(@RequestParam(defaultValue = "supplier") String section,
                @RequestParam(required = false) String edit, Model model) {
        MasterDataSection selected = findSection(section);
        List<MasterDataService.Row> rows = service.rows(selected);
        MasterDataForm form;
        if (edit == null) {
            form = new MasterDataForm();
            if (selected == MasterDataSection.MACHINE) {
                form.setStatus("운영");
            }
        } else {
            form = findRow(rows, edit).getForm();
        }
        model.addAttribute("masterDataForm", form);
        return showPage(selected, edit, rows, model);
    }

    @PostMapping("/master-data")
    String save(@RequestParam String section, @RequestParam(required = false) String edit,
                 MasterDataForm form, BindingResult errors, Model model) {
        MasterDataSection selected = findSection(section);
        List<MasterDataService.Row> rows = service.rows(selected);
        MasterDataService.Row original = edit == null ? null : findRow(rows, edit);
        validate(selected, form, errors);
        if (!errors.hasErrors()) {
            if (service.isPreview()) {
                model.addAttribute("checked", true);
            } else {
                try {
                    boolean changed = service.save(selected, original, form);
                    model.addAttribute("saveMessage", changed ? "기본 정보를 저장했습니다." : "변경된 항목이 없습니다.");
                    rows = service.rows(selected);
                    if (selected == MasterDataSection.CONTACT && original != null) {
                        edit = form.getManagerId() + "-" + form.getPhone();
                    }
                } catch (MasterDataService.MissingRow error) {
                    errors.reject("missing", "수정할 항목을 찾을 수 없습니다. 목록을 다시 확인하세요.");
                } catch (DuplicateKeyException error) {
                    errors.reject("duplicate", "같은 값으로 등록된 항목이 있습니다. 이름, 주소 또는 연락처를 확인하세요.");
                } catch (DataIntegrityViolationException error) {
                    errors.reject("invalid", "기본 정보를 저장할 수 없습니다. 입력값과 관련 항목을 확인하세요.");
                }
            }
        }
        return showPage(selected, edit, rows, model);
    }

    private String showPage(MasterDataSection selected, String edit, List<MasterDataService.Row> rows, Model model) {
        model.addAttribute("previewMode", service.isPreview());
        model.addAttribute("sections", MasterDataSection.values());
        model.addAttribute("section", selected);
        model.addAttribute("edit", edit);
        model.addAttribute("formTitle", selected.getLabel() + (edit == null ? " 등록 입력" : " 수정 입력"));
        model.addAttribute("rows", rows);
        model.addAttribute("managerOptions", service.managerOptions());
        model.addAttribute("storeOptions", service.storeOptions());
        model.addAttribute("supplierOptions", service.supplierOptions());
        model.addAttribute("machineTypes", MACHINE_TYPES);
        model.addAttribute("machineStatuses", MACHINE_STATUSES);
        return "master-data";
    }

    private MasterDataSection findSection(String key) {
        for (MasterDataSection section : MasterDataSection.values()) {
            if (section.getKey().equals(key)) {
                return section;
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "알 수 없는 관리 항목입니다.");
    }

    private MasterDataService.Row findRow(List<MasterDataService.Row> rows, String key) {
        for (MasterDataService.Row row : rows) {
            if (row.getKey().equals(key)) {
                return row;
            }
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "선택한 항목을 찾을 수 없습니다.");
    }

    private void validate(MasterDataSection section, MasterDataForm form, BindingResult errors) {
        if (section != MasterDataSection.CONTACT) {
            requireText(errors, "name", form.getName(), section.getNameLength());
        }
        if (section == MasterDataSection.SUPPLIER) {
            requireText(errors, "phone", form.getPhone(), 30);
            requireText(errors, "address", form.getAddress(), 200);
        } else if (section == MasterDataSection.CONTACT) {
            requireOption(errors, "managerId", form.getManagerId(), service.managerOptions());
            requireText(errors, "phone", form.getPhone(), 20);
        } else if (section == MasterDataSection.STORE) {
            requireText(errors, "address", form.getAddress(), 100);
            requireText(errors, "region", form.getRegion(), 20);
            requireTime(errors, "opensAt", form.getOpensAt());
            requireTime(errors, "closesAt", form.getClosesAt());
            requireOption(errors, "managerId", form.getManagerId(), service.managerOptions());
        } else if (section == MasterDataSection.MACHINE) {
            validateMachine(form, errors);
        } else if (section == MasterDataSection.PRODUCT) {
            requireText(errors, "productType", form.getProductType(), 50);
            requireOption(errors, "supplierId", form.getSupplierId(), service.supplierOptions());
        }
    }

    private void validateMachine(MasterDataForm form, BindingResult errors) {
        requireOption(errors, "storeId", form.getStoreId(), service.storeOptions());
        if (form.getMachineType() == null || !MACHINE_TYPES.contains(form.getMachineType())) {
            errors.rejectValue("machineType", "choice", "기계 종류를 선택하세요.");
        }
        if (form.getStatus() == null || !MACHINE_STATUSES.contains(form.getStatus())) {
            errors.rejectValue("status", "choice", "기계 상태를 선택하세요.");
        }
        String price = form.getPrice();
        if (price == null || !price.matches("[0-9]{1,10}") || Long.parseLong(price) == 0) {
            errors.rejectValue("price", "range", "이용가격은 1 이상인 10자리 이하의 정수로 입력하세요.");
        }
        if (GACHA_MACHINE.equals(form.getMachineType())) {
            form.setTargetWinRate(null);
        } else if (CLAW_MACHINE.equals(form.getMachineType())) {
            String rate = form.getTargetWinRate();
            if (rate == null || !rate.matches("[0-9]{1,3}(\\.[0-9]{1,2})?")
                    || new BigDecimal(rate).compareTo(BigDecimal.valueOf(100)) > 0) {
                errors.rejectValue("targetWinRate", "range", "목표성공률은 0~100의 수로 소수 둘째 자리까지 입력하세요.");
            }
        }
    }

    private void requireText(BindingResult errors, String field, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            errors.rejectValue(field, "required", "필수 입력 항목입니다.");
        } else if (value.codePointCount(0, value.length()) > maxLength) {
            errors.rejectValue(field, "length", maxLength + "자 이하로 입력하세요.");
        }
    }

    private void requireTime(BindingResult errors, String field, String value) {
        if (value == null || !value.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) {
            errors.rejectValue(field, "time", "시간을 00:00~23:59의 HH:mm 형식으로 입력하세요.");
        }
    }

    private void requireOption(BindingResult errors, String field, String value, List<MasterDataService.Option> options) {
        for (MasterDataService.Option option : options) {
            if (option.getId().equals(value)) {
                return;
            }
        }
        errors.rejectValue(field, "choice", "목록에 있는 값을 선택하세요.");
    }
}
