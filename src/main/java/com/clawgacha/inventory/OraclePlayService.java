package com.clawgacha.inventory;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Profile("oracle")
@Service
class OraclePlayService implements PlayService {
    private static final Pattern VERSION_PATTERN = Pattern.compile("현재 버전\\s+([0-9]+)");

    private final PlayRepository repository;

    OraclePlayService(PlayRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<StoreOption> stores() {
        return repository.stores();
    }

    @Override
    public List<MachineOption> machines() {
        return repository.machines();
    }

    @Override
    public List<PlacementOption> placements() {
        return repository.placements();
    }

    @Override
    public List<PlacementOption> placementsFor(String machineId) {
        return repository.placementsFor(machineId);
    }

    @Override
    public boolean hasStore(String storeId) {
        return repository.hasStore(storeId);
    }

    @Override
    public MachineOption findMachine(String machineId) {
        return repository.findMachine(machineId);
    }

    @Override
    public PlayRecord findPlay(String playId) {
        return repository.findPlay(playId);
    }

    @Override
    public List<PlayRecord> searchPlays(PlaySearchCriteria criteria) {
        return repository.searchPlays(criteria);
    }

    @Override
    public List<CorrectionLog> correctionsFor(String playId) {
        return repository.correctionsFor(playId);
    }

    @Override
    @Transactional
    public CreatedPlay createPlay(CreatePlayCommand command) {
        BigDecimal machineId = PlayRepository.parseId(command.machineId());
        BigDecimal productId = PlayRepository.parseId(command.productId());
        if (machineId == null || productId == null) {
            throw new Rejected("유효한 기계와 상품을 선택하세요.");
        }

        if (!repository.lockMachine(machineId)) {
            throw new Rejected("등록되지 않은 기계입니다.");
        }
        MachineOption machine = repository.findMachine(command.machineId());
        if (!machine.storeId().equals(command.storeId())) {
            throw new Rejected("선택한 매장에 등록된 기계가 아닙니다.");
        }
        if (!"운영".equals(machine.status())) {
            throw new Rejected("운영 중인 기계에 플레이를 등록하세요.");
        }

        try {
            return repository.insertPlay(machineId, productId, command.resultStatus(),
                command.paidAmount(), command.playedAt());
        } catch (DataAccessException error) {
            SQLException sql = sqlException(error);
            if (sql != null) {
                String message = switch (sql.getErrorCode()) {
                    case 20001 -> "지급할 재고가 부족합니다. 현재 재고를 확인하세요.";
                    case 20006, 2291 -> "이 기계에 배치되지 않은 상품입니다.";
                    case 20007 -> "고장 기계에는 플레이를 등록할 수 없습니다.";
                    default -> null;
                };
                if (message != null) {
                    throw new Rejected(message, error);
                }
            }
            throw error;
        }
    }

    @Override
    @Transactional
    public CorrectionOutcome correctPlay(CorrectPlayCommand command) {
        BigDecimal playId = PlayRepository.parseId(command.playId());
        BigDecimal newProductId = PlayRepository.parseId(command.newProductId());
        if (playId == null || newProductId == null) {
            throw new Rejected("유효한 플레이 기록과 상품을 선택하세요.");
        }

        try {
            return repository.correctPlay(playId, command.expectedVersion(), command.newResult(),
                newProductId, command.reason());
        } catch (DataAccessException error) {
            SQLException sql = sqlException(error);
            if (sql != null) {
                int code = sql.getErrorCode();
                if (code == 20002) {
                    Integer latest = extractVersion(sql.getMessage());
                    String detail = latest == null
                        ? "이미 다른 작업에서 정정된 기록입니다. 최신 버전을 다시 조회한 뒤 정정하세요."
                        : "이미 정정된 기록입니다(현재 버전 " + latest + "). 최신 버전을 다시 조회한 뒤 정정하세요.";
                    throw new VersionConflict(detail, command.playId(), latest, error);
                }
                String message = switch (code) {
                    case 20001 -> "지급할 재고가 부족하여 정정이 취소되었습니다.";
                    case 20004 -> "변경할 결과 또는 상품을 선택하고 200자 이내 사유를 입력하세요.";
                    case 20005 -> "플레이 기록을 찾을 수 없습니다.";
                    case 20006, 2291 -> "이 기계에 배치되지 않은 상품입니다.";
                    default -> null;
                };
                if (message != null) {
                    throw new Rejected(message, error);
                }
            }
            throw error;
        }
    }

    private SQLException sqlException(DataAccessException error) {
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) {
                return sql;
            }
        }
        return null;
    }

    private Integer extractVersion(String message) {
        if (message == null) {
            return null;
        }
        Matcher matcher = VERSION_PATTERN.matcher(message);
        if (matcher.find()) {
            return Integer.valueOf(matcher.group(1));
        }
        return null;
    }
}
