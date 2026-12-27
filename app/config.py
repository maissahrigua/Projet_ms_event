from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    service_name: str = "ms-registration-service"
    port: int = 8000
    mongo_url: str = "mongodb://localhost:27017"
    mongo_database: str = "campuslife_registrations"
    student_service_url: str = "http://localhost:3000"
    event_service_url: str = "http://localhost:8082"
    request_timeout_seconds: float = 2.5
    kafka_bootstrap_servers: str = "localhost:9092"
    kafka_topic_registration_confirmed: str = "registration.confirmed"

    model_config = SettingsConfigDict(env_file=".env", extra="ignore")


settings = Settings()
