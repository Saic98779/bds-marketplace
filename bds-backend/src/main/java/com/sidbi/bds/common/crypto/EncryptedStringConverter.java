package com.sidbi.bds.common.crypto;

import org.springframework.data.convert.PropertyValueConverter;
import org.springframework.data.convert.ValueConversionContext;

public class EncryptedStringConverter implements PropertyValueConverter<String, String, ValueConversionContext<?>> {

    @Override
    public String read(String value, ValueConversionContext<?> context) {
        return FieldCrypto.get().decrypt(value);
    }

    @Override
    public String write(String value, ValueConversionContext<?> context) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        return FieldCrypto.get().encrypt(value);
    }
}
