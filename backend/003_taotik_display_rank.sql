-- APPLIED to project hmsdtkjtetsepdvmzuys (migration "taotik_display_rank"). Kept here as the record.
-- Taotik: a DISPLAY-ONLY badge rank that exactly one account can hold. It lives in the existing rank system, so
-- social_author_json() already returns it for profiles, posts and messages. It grants nothing.

alter table public.social_user_ranks drop constraint if exists social_user_ranks_rank_check;
alter table public.social_user_ranks
  add constraint social_user_ranks_rank_check
  check (rank = any (array['beta_tester','verified','premium','pro','taotik']));

alter table public.social_badges drop constraint if exists social_badges_rank_check;
alter table public.social_badges
  add constraint social_badges_rank_check
  check (rank = any (array['owner','developer','admin','beta_tester','verified','premium','pro','taotik','free']));

insert into public.social_badges (rank, label, sort) values ('taotik', 'Taotik', 9) on conflict (rank) do nothing;

create unique index if not exists social_user_ranks_single_taotik
  on public.social_user_ranks (rank) where rank = 'taotik';

-- social_set_rank / social_set_badge_image were replaced to accept 'taotik'
-- (assigning Taotik moves it from the previous holder; staff accounts are rejected). See the live database for bodies.

-- Assign (as done for @makisensei), from the SQL editor:
--   delete from public.social_user_ranks where rank='taotik';
--   insert into public.social_user_ranks (user_id, rank) select user_id, 'taotik' from public.social_profiles where username='makisensei'
--     on conflict (user_id) do update set rank='taotik', set_at=now();
-- Or in the app as Owner/Developer: Admin > set rank > Taotik.
