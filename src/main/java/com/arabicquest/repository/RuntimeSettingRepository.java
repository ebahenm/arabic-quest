// Repository for DB-stored runtime toggles.
package com.arabicquest.repository;

import com.arabicquest.model.RuntimeSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface RuntimeSettingRepository extends JpaRepository<RuntimeSetting, String> {
}
