package pt.kaminho.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleValidatorTest {

    private fun validate(
        brand: String = "BMW",
        model: String = "320d",
        year: String = "2020",
        plate: String = "12-aa-34",
        photoUrl: String = ""
    ) = VehicleValidator.validate("driver-1", brand, model, year, plate, photoUrl, currentYear = 2026)

    private fun errorOf(result: VehicleValidation) = (result as VehicleValidation.Invalid).message

    @Test
    fun US05_valid_vehicle_is_normalized() {
        val result = validate(brand = "  BMW ", plate = " 12-aa-34 ")
        val vehicle = (result as VehicleValidation.Valid).vehicle
        assertEquals("BMW", vehicle.brand)
        assertEquals("12-AA-34", vehicle.plate)
        assertEquals(2020, vehicle.year)
    }

    @Test
    fun US05_missing_brand_is_rejected() {
        assertEquals("Indica a marca do veículo.", errorOf(validate(brand = " ")))
    }

    @Test
    fun US05_year_outside_allowed_range_is_rejected() {
        assertEquals("O ano deve estar entre 1900 e 2027.", errorOf(validate(year = "1899")))
        assertEquals("O ano deve estar entre 1900 e 2027.", errorOf(validate(year = "2028")))
        assertEquals("Indica um ano válido para o veículo.", errorOf(validate(year = "abc")))
    }

    @Test
    fun US05_next_year_model_is_accepted() {
        assertTrue(validate(year = "2027") is VehicleValidation.Valid)
    }

    @Test
    fun US05_photo_url_must_be_http_or_https() {
        assertTrue(validate(photoUrl = "https://exemplo.pt/carro.jpg") is VehicleValidation.Valid)
        assertEquals(
            "A fotografia deve ter um URL válido iniciado por https:// ou http://.",
            errorOf(validate(photoUrl = "ftp://exemplo.pt/carro.jpg"))
        )
        assertFalse(VehicleValidator.isHttpUrl("carro.jpg"))
    }
}
