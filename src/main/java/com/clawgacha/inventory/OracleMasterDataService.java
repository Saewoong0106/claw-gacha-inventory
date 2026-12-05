package com.clawgacha.inventory;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Profile("oracle")
@Service
class OracleMasterDataService implements MasterDataService {
    private final MasterDataRepository repository;

    OracleMasterDataService(MasterDataRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<Option> supplierOptions() {
        return repository.supplierOptions();
    }

    @Override
    public List<Option> managerOptions() {
        return repository.managerOptions();
    }

    @Override
    public List<Option> storeOptions() {
        return repository.storeOptions();
    }

    @Override
    public List<Row> rows(MasterDataSection section) {
        return repository.rows(section);
    }

    @Override
    @Transactional
    public boolean save(MasterDataSection section, Row original, MasterDataForm form) {
        if (original == null) {
            repository.insert(section, form);
            return true;
        }
        return repository.update(section, original, form);
    }
}
