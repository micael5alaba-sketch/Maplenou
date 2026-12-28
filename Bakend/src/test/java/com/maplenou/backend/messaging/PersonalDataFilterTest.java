package com.maplenou.backend.messaging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PersonalDataFilterTest {

    @Test
    void phoneNumbersEmailsAndSocialHandlesAreStillBlocked() {
        assertTrue(PersonalDataFilter.containsPersonalData("Appelez-moi au 90 12 34 56"));
        assertTrue(PersonalDataFilter.containsPersonalData("ecrivez a nom@exemple.com"));
        assertTrue(PersonalDataFilter.containsPersonalData("on continue sur WhatsApp"));
    }

    @Test
    void aSharedLocationLinkIsAllowedEvenThoughItContainsLongNumbers() {
        assertFalse(PersonalDataFilter.containsPersonalData("Ma position : https://www.google.com/maps?q=6.13751234,1.21234567"));
        assertFalse(PersonalDataFilter.containsPersonalData("https://maps.google.com/?q=6.1375123,1.2123456"));
        assertFalse(PersonalDataFilter.containsPersonalData("https://maps.app.goo.gl/AbCdEf123"));
    }

    @Test
    void aPhoneNumberHiddenNextToALocationLinkIsStillBlocked() {
        assertTrue(PersonalDataFilter.containsPersonalData("https://www.google.com/maps?q=6.1,1.2 appelle le 90123456"));
    }

    @Test
    void ordinaryLinksAndTextAreNotBlocked() {
        assertFalse(PersonalDataFilter.containsPersonalData("Voici le produit : https://maplenou-web.onrender.com/?produit=sac-cuir"));
        assertFalse(PersonalDataFilter.containsPersonalData("Je suis devant la pharmacie, a cote du marche"));
    }
}
