-- Apsis Client friends: paste this whole file into Supabase → SQL Editor and press Run.
-- Safe to run again after an update. Also turn on Authentication → Sign In / Providers → "Allow anonymous sign-ins".
--
-- The app only ever has the public anon key, so all protection is here:
--   * you can see and change your own profile and status only,
--   * friends (both sides agreed) can see each other's status,
--   * messages can be read and written only by two people who are friends right now.

create table if not exists public.profiles (
  id uuid primary key references auth.users (id) on delete cascade,
  username text not null check (username ~ '^[A-Za-z0-9_]{3,16}$'),
  friend_code text not null unique,
  created_at timestamptz not null default now()
);
create unique index if not exists profiles_username_key on public.profiles (lower(username));

create table if not exists public.presence (
  user_id uuid primary key references public.profiles (id) on delete cascade,
  status text not null default 'offline' check (status in ('offline', 'online', 'ingame')),
  version text check (length(version) <= 40),
  activity text check (length(activity) <= 80),
  updated_at timestamptz not null default now()
);

create table if not exists public.friendships (
  id bigint generated always as identity primary key,
  requester uuid not null references public.profiles (id) on delete cascade,
  addressee uuid not null references public.profiles (id) on delete cascade,
  status text not null default 'pending' check (status in ('pending', 'accepted')),
  created_at timestamptz not null default now(),
  check (requester <> addressee)
);
create unique index if not exists friendships_pair_key on public.friendships (least(requester, addressee), greatest(requester, addressee));
create index if not exists friendships_addressee_idx on public.friendships (addressee);

create table if not exists public.messages (
  id bigint generated always as identity primary key,
  sender uuid not null references public.profiles (id) on delete cascade,
  recipient uuid not null references public.profiles (id) on delete cascade,
  body text not null check (length(btrim(body)) between 1 and 500),
  created_at timestamptz not null default now(),
  read_at timestamptz,
  check (sender <> recipient)
);
create index if not exists messages_pair_idx on public.messages (least(sender, recipient), greatest(sender, recipient), id desc);
create index if not exists messages_unread_idx on public.messages (recipient) where read_at is null;

-- ------------------------------------------------------------------ who may see what
create or replace function public.is_friend(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.friendships f where f.status = 'accepted'
    and ((f.requester = auth.uid() and f.addressee = other) or (f.addressee = auth.uid() and f.requester = other)));
$$;
create or replace function public.is_connected(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (select 1 from public.friendships f
    where (f.requester = auth.uid() and f.addressee = other) or (f.addressee = auth.uid() and f.requester = other));
$$;

alter table public.profiles enable row level security;
alter table public.presence enable row level security;
alter table public.friendships enable row level security;
alter table public.messages enable row level security;

drop policy if exists "own or connected" on public.profiles;
create policy "own or connected" on public.profiles for select to authenticated using (id = (select auth.uid()) or public.is_connected(id));
drop policy if exists "own" on public.profiles;
create policy "own" on public.profiles for update to authenticated using (id = (select auth.uid())) with check (id = (select auth.uid()));

drop policy if exists "own or friend" on public.presence;
create policy "own or friend" on public.presence for select to authenticated using (user_id = (select auth.uid()) or public.is_friend(user_id));
drop policy if exists "own insert" on public.presence;
create policy "own insert" on public.presence for insert to authenticated with check (user_id = (select auth.uid()));
drop policy if exists "own update" on public.presence;
create policy "own update" on public.presence for update to authenticated using (user_id = (select auth.uid())) with check (user_id = (select auth.uid()));

drop policy if exists "mine" on public.friendships;
create policy "mine" on public.friendships for select to authenticated using ((select auth.uid()) in (requester, addressee));
drop policy if exists "mine delete" on public.friendships;
create policy "mine delete" on public.friendships for delete to authenticated using ((select auth.uid()) in (requester, addressee));

drop policy if exists "between friends" on public.messages;
create policy "between friends" on public.messages for select to authenticated
  using ((sender = (select auth.uid()) and public.is_friend(recipient)) or (recipient = (select auth.uid()) and public.is_friend(sender)));
drop policy if exists "send to friends" on public.messages;
create policy "send to friends" on public.messages for insert to authenticated with check (sender = (select auth.uid()) and public.is_friend(recipient));

-- Only what the app needs. No one can write friend codes, accept for someone else or edit messages.
revoke all on public.profiles, public.presence, public.friendships, public.messages from anon, authenticated;
grant select on public.profiles, public.presence, public.friendships, public.messages to authenticated;
grant update (username) on public.profiles to authenticated;
grant insert (user_id, status, version, activity), update (status, version, activity) on public.presence to authenticated;
grant delete on public.friendships to authenticated;
grant insert (sender, recipient, body) on public.messages to authenticated;

-- The database's clock decides when someone was last seen, not theirs.
create or replace function public.touch_presence() returns trigger language plpgsql set search_path = '' as $$
begin new.updated_at := now(); return new; end $$;
drop trigger if exists touch on public.presence;
create trigger touch before insert or update on public.presence for each row execute function public.touch_presence();

create or replace function public.limit_messages() returns trigger language plpgsql security definer set search_path = '' as $$
begin
  if (select count(*) from public.messages m where m.sender = new.sender and m.created_at > now() - interval '10 seconds') >= 15 then
    raise exception 'You''re sending messages too fast. Wait a few seconds.';
  end if;
  return new;
end $$;
drop trigger if exists slow_down on public.messages;
create trigger slow_down before insert on public.messages for each row execute function public.limit_messages();

-- ------------------------------------------------------------------ what the app calls
-- Makes your profile the first time (needs a username), or renames you.
create or replace function public.set_username(name text) returns void
language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid(); code text;
begin
  if me is null then raise exception 'Not signed in.'; end if;
  if name !~ '^[A-Za-z0-9_]{3,16}$' then raise exception 'Use 3 to 16 letters, numbers or underscores.'; end if;
  if exists (select 1 from public.profiles p where lower(p.username) = lower(name) and p.id <> me) then raise exception 'That username is taken.'; end if;
  update public.profiles set username = name where id = me;
  if found then return; end if;
  loop
    -- 8 characters, without ones that look alike
    select string_agg(substr('ABCDEFGHJKMNPQRSTUVWXYZ23456789', 1 + (get_byte(decode(replace(gen_random_uuid()::text, '-', ''), 'hex'), 0) % 31), 1), '')
      into code from generate_series(1, 8);
    exit when not exists (select 1 from public.profiles p where p.friend_code = code);
  end loop;
  insert into public.profiles (id, username, friend_code) values (me, name, code);
end $$;

-- Add by username or friend code. If they had already asked you, you're friends right away.
create or replace function public.send_friend_request(handle text) returns text
language plpgsql security definer set search_path = '' as $$
declare me uuid := auth.uid(); them public.profiles; f public.friendships;
  clean text := btrim(handle);
begin
  if not exists (select 1 from public.profiles p where p.id = me) then raise exception 'Pick a username first.'; end if;
  select * into them from public.profiles p where lower(p.username) = lower(clean) or p.friend_code = upper(replace(clean, '-', ''))
    order by (lower(p.username) = lower(clean)) desc limit 1;
  if them.id is null then raise exception 'No one with that username or friend code.'; end if;
  if them.id = me then raise exception 'That''s you.'; end if;
  select * into f from public.friendships x where least(x.requester, x.addressee) = least(me, them.id) and greatest(x.requester, x.addressee) = greatest(me, them.id);
  if f.status = 'accepted' then raise exception 'You''re already friends with %.', them.username; end if;
  if f.requester = me then raise exception 'You already asked %. They need to accept.', them.username; end if;
  if f.id is not null then update public.friendships set status = 'accepted' where id = f.id; return 'accepted'; end if;
  if (select count(*) from public.friendships x where x.requester = me and x.status = 'pending') >= 50 then raise exception 'Too many open requests. Cancel some first.'; end if;
  insert into public.friendships (requester, addressee) values (me, them.id);
  return 'pending';
end $$;

-- Only the person who was asked can accept.
create or replace function public.accept_friend_request(request bigint) returns void
language plpgsql security definer set search_path = '' as $$
begin
  update public.friendships set status = 'accepted' where id = request and addressee = auth.uid() and status = 'pending';
  if not found then raise exception 'That request is gone.'; end if;
end $$;

create or replace function public.mark_read(friend uuid) returns void
language sql security definer set search_path = '' as $$
  update public.messages set read_at = now() where recipient = auth.uid() and sender = friend and read_at is null;
$$;

-- These run with your own rights, so the rules above decide what comes back.
create or replace function public.set_status(new_status text, new_version text, new_activity text) returns void
language sql set search_path = '' as $$
  insert into public.presence (user_id, status, version, activity) values (auth.uid(), new_status, left(new_version, 40), left(new_activity, 80))
  on conflict (user_id) do update set status = excluded.status, version = excluded.version, activity = excluded.activity;
$$;
create or replace function public.remove_friend(friendship bigint) returns void
language sql set search_path = '' as $$ delete from public.friendships where id = friendship; $$;
create or replace function public.send_message(friend uuid, message text) returns jsonb
language sql set search_path = '' as $$
  insert into public.messages (sender, recipient, body) values (auth.uid(), friend, btrim(message))
  returning jsonb_build_object('id', id, 'mine', true, 'body', body, 'at', created_at);
$$;
create or replace function public.get_messages(friend uuid, before_id bigint default null) returns jsonb
language sql stable set search_path = '' as $$
  select coalesce(jsonb_agg(m order by (m ->> 'id')::bigint), '[]'::jsonb) from (
    select jsonb_build_object('id', id, 'mine', sender = auth.uid(), 'body', body, 'at', created_at) as m from public.messages
    where least(sender, recipient) = least(auth.uid(), friend) and greatest(sender, recipient) = greatest(auth.uid(), friend)
      and (before_id is null or id < before_id)
    order by id desc limit 50) t;
$$;
-- Everything the Friends tab shows, in one call. No heartbeat for 2.5 minutes counts as offline.
create or replace function public.get_social() returns jsonb
language sql stable set search_path = '' as $$
  select jsonb_build_object(
    'me', (select jsonb_build_object('id', id, 'username', username, 'code', friend_code) from public.profiles where id = auth.uid()),
    'friends', (select coalesce(jsonb_agg(jsonb_build_object(
        'id', p.id, 'friendship', f.id, 'state', case when f.status = 'accepted' then 'friend' when f.requester = auth.uid() then 'sent' else 'received' end,
        'username', p.username,
        'status', case when s.updated_at > now() - interval '150 seconds' then s.status else 'offline' end,
        'version', s.version, 'activity', s.activity, 'seen', s.updated_at,
        'unread', (select count(*) from public.messages m where m.sender = p.id and m.recipient = auth.uid() and m.read_at is null),
        'last', (select max(m.id) from public.messages m where least(m.sender, m.recipient) = least(p.id, auth.uid()) and greatest(m.sender, m.recipient) = greatest(p.id, auth.uid()))
      )), '[]'::jsonb)
      from public.friendships f
      join public.profiles p on p.id = case when f.requester = auth.uid() then f.addressee else f.requester end
      left join public.presence s on s.user_id = p.id));
$$;

revoke execute on function public.is_friend(uuid), public.is_connected(uuid), public.set_username(text), public.send_friend_request(text),
  public.accept_friend_request(bigint), public.mark_read(uuid), public.set_status(text, text, text), public.remove_friend(bigint),
  public.send_message(uuid, text), public.get_messages(uuid, bigint), public.get_social(),
  public.touch_presence(), public.limit_messages() from public, anon;
grant execute on function public.is_friend(uuid), public.is_connected(uuid), public.set_username(text), public.send_friend_request(text),
  public.accept_friend_request(bigint), public.mark_read(uuid), public.set_status(text, text, text), public.remove_friend(bigint),
  public.send_message(uuid, text), public.get_messages(uuid, bigint), public.get_social() to authenticated;

-- Live updates (the rules above apply to these too).
do $$
declare t text;
begin
  foreach t in array array['presence', 'friendships', 'messages'] loop
    if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = t) then
      execute format('alter publication supabase_realtime add table public.%I', t);
    end if;
  end loop;
end $$;
