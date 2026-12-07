-- Private, owner-scoped experiment publishing. Run uploads before calling the RPC;
-- the experiment and share become visible together in this transaction.
create extension if not exists pgcrypto with schema extensions;

create table if not exists public.numbiex_experiments (
  id uuid primary key,
  client_id uuid not null,
  owner_id uuid not null references auth.users(id) on delete cascade,
  title text not null check (length(title) between 1 and 160),
  note text not null default '' check (length(note) <= 4000),
  created_at timestamptz not null default now(),
  unique (owner_id, client_id)
);

create table if not exists public.numbiex_runs (
  id uuid primary key,
  experiment_id uuid not null references public.numbiex_experiments(id) on delete cascade,
  owner_id uuid not null references auth.users(id) on delete cascade,
  run_order integer not null check (run_order in (0, 1)),
  label text not null check (length(label) between 1 and 120),
  note text not null default '' check (length(note) <= 4000),
  object_path text not null,
  unique (experiment_id, id),
  unique (experiment_id, run_order),
  unique (object_path)
);

create table if not exists public.numbiex_shares (
  experiment_id uuid primary key references public.numbiex_experiments(id) on delete cascade,
  owner_id uuid not null references auth.users(id) on delete cascade,
  token_hash text not null unique,
  created_at timestamptz not null default now(),
  revoked_at timestamptz
);

alter table public.numbiex_experiments enable row level security;
alter table public.numbiex_runs enable row level security;
alter table public.numbiex_shares enable row level security;

create policy "owners read their experiments" on public.numbiex_experiments
  for select to authenticated using (owner_id = (select auth.uid()));
create policy "owners write their experiments" on public.numbiex_experiments
  for all to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));
create policy "owners read their runs" on public.numbiex_runs
  for select to authenticated using (owner_id = (select auth.uid()));
create policy "owners write their runs" on public.numbiex_runs
  for all to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));
create policy "owners read their shares" on public.numbiex_shares
  for select to authenticated using (owner_id = (select auth.uid()));
create policy "owners maintain their shares" on public.numbiex_shares
  for all to authenticated using (owner_id = (select auth.uid())) with check (owner_id = (select auth.uid()));

grant select, insert, update, delete on public.numbiex_experiments to authenticated;
grant select, insert, update, delete on public.numbiex_runs to authenticated;
grant select, insert, update, delete on public.numbiex_shares to authenticated;

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('numbiex-recordings', 'numbiex-recordings', false, 52428800, array['application/octet-stream'])
on conflict (id) do update set public = false;

create policy "users manage only their Numbiex objects" on storage.objects
  for all to authenticated
  using (bucket_id = 'numbiex-recordings' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'numbiex-recordings' and (storage.foldername(name))[1] = (select auth.uid())::text);

create or replace function public.publish_numbiex_experiment(
  p_client_id uuid,
  p_title text,
  p_note text,
  p_runs jsonb
) returns jsonb
language plpgsql
security invoker
set search_path = ''
as $$
declare
  v_owner uuid := auth.uid();
  v_experiment uuid;
  v_token text;
  v_run jsonb;
  v_run_id uuid;
  v_path text;
  v_count integer := 0;
  v_order integer;
begin
  if v_owner is null then raise exception 'Sign-in required'; end if;
  if p_title is null or length(trim(p_title)) not between 1 and 160 or length(coalesce(p_note, '')) > 4000 then
    raise exception 'Invalid experiment title or note';
  end if;
  if jsonb_typeof(p_runs) <> 'array' or jsonb_array_length(p_runs) <> 2 then
    raise exception 'Exactly two runs are required';
  end if;

  for v_run in select value from jsonb_array_elements(p_runs)
  loop
    v_run_id := (v_run->>'id')::uuid;
    v_path := v_run->>'object_path';
    if v_path <> (v_owner::text || '/' || p_client_id::text || '/' || v_run_id::text || '.nmbx') then
      raise exception 'Recording path is outside the experiment owner scope';
    end if;
    if not exists (
      select 1 from storage.objects o
      where o.bucket_id = 'numbiex-recordings' and o.name = v_path
        and (storage.foldername(o.name))[1] = v_owner::text
    ) then raise exception 'Required recording upload is missing'; end if;
    v_count := v_count + 1;
  end loop;
  if v_count <> 2 then raise exception 'Both recording uploads are required'; end if;

  insert into public.numbiex_experiments(id, client_id, owner_id, title, note)
  values (p_client_id, p_client_id, v_owner, trim(p_title), coalesce(p_note, ''))
  on conflict (owner_id, client_id) do update set title = excluded.title, note = excluded.note
  returning id into v_experiment;

  delete from public.numbiex_runs where experiment_id = v_experiment and owner_id = v_owner;
  for v_run, v_order in select value, (ordinality - 1)::integer from jsonb_array_elements(p_runs) with ordinality
  loop
    v_run_id := (v_run->>'id')::uuid;
    v_path := v_run->>'object_path';
    insert into public.numbiex_runs(id, experiment_id, owner_id, run_order, label, note, object_path)
    values (v_run_id, v_experiment, v_owner, v_order, left(trim(v_run->>'label'), 120), left(coalesce(v_run->>'note', ''), 4000), v_path);
  end loop;

  v_token := encode(extensions.gen_random_bytes(32), 'hex');
  insert into public.numbiex_shares(experiment_id, owner_id, token_hash, revoked_at)
  values (v_experiment, v_owner, encode(extensions.digest(v_token, 'sha256'), 'hex'), null)
  on conflict (experiment_id) do update
    set owner_id = excluded.owner_id, token_hash = excluded.token_hash, created_at = now(), revoked_at = null;

  return jsonb_build_object('experiment_id', v_experiment, 'share_token', v_token);
end;
$$;

create or replace function public.revoke_numbiex_share(p_experiment_id uuid)
returns boolean
language plpgsql
security invoker
set search_path = ''
as $$
declare v_owner uuid := auth.uid();
begin
  if v_owner is null then raise exception 'Sign-in required'; end if;
  update public.numbiex_shares set revoked_at = now()
  where experiment_id = p_experiment_id and owner_id = v_owner;
  return found;
end;
$$;

grant execute on function public.publish_numbiex_experiment(uuid, text, text, jsonb) to authenticated;
grant execute on function public.revoke_numbiex_share(uuid) to authenticated;
