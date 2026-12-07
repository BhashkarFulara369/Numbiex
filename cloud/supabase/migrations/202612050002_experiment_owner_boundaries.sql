-- Keep every run and share within the owner boundary of its experiment.
-- NOT VALID allows legacy rows to remain readable while enforcing this rule on new writes.
alter table public.numbiex_experiments
  add constraint numbiex_experiments_owner_id_id_unique unique (owner_id, id);

alter table public.numbiex_runs
  add constraint numbiex_runs_owner_experiment_fk
  foreign key (owner_id, experiment_id)
  references public.numbiex_experiments (owner_id, id)
  on delete cascade
  not valid;

alter table public.numbiex_shares
  add constraint numbiex_shares_owner_experiment_fk
  foreign key (owner_id, experiment_id)
  references public.numbiex_experiments (owner_id, id)
  on delete cascade
  not valid;

-- Client table writes could bypass the owner-checked publishing and revoke RPCs.
drop policy if exists "owners write their experiments" on public.numbiex_experiments;
drop policy if exists "owners write their runs" on public.numbiex_runs;
drop policy if exists "owners maintain their shares" on public.numbiex_shares;

revoke insert, update, delete on public.numbiex_experiments from authenticated;
revoke insert, update, delete on public.numbiex_runs from authenticated;
revoke insert, update, delete on public.numbiex_shares from authenticated;
grant select on public.numbiex_experiments to authenticated;
grant select on public.numbiex_runs to authenticated;
grant select on public.numbiex_shares to authenticated;

-- These definer functions are the only client write path. They validate auth.uid(),
-- owner-scoped object paths and uploaded objects before changing share records.
alter function public.publish_numbiex_experiment(uuid, text, text, jsonb) security definer;
alter function public.publish_numbiex_experiment(uuid, text, text, jsonb) set search_path = '';
alter function public.revoke_numbiex_share(uuid) security definer;
alter function public.revoke_numbiex_share(uuid) set search_path = '';

revoke all on function public.publish_numbiex_experiment(uuid, text, text, jsonb) from public, anon;
revoke all on function public.revoke_numbiex_share(uuid) from public, anon;
grant execute on function public.publish_numbiex_experiment(uuid, text, text, jsonb) to authenticated;
grant execute on function public.revoke_numbiex_share(uuid) to authenticated;
