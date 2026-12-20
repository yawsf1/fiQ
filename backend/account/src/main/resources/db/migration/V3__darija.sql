-- Moroccan Darija (ISO 639-3 code ary) joins the languages a person can choose.
alter table profile drop constraint profile_language_check;
alter table profile add constraint profile_language_check check (language in ('en', 'fr', 'ar', 'ary'));
